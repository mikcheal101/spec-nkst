package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.api.request.MemberRequest;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.api.response.CredentialStatusResponse;
import com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.api.response.OneTimeCredential;
import com.mikkytrionze.churchmanagement.member.application.mapper.MemberMapper;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.BaptismRecord;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismStateRules;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.exception.DuplicateResourceException;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import com.mikkytrionze.role.application.dto.ERole;
import com.mikkytrionze.role.application.dto.UserUpdatedEvent;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class MemberServiceImpl implements MemberService {

    private final MemberRepository memberRepository;
    private final BaptismRecordService baptismRecordService;
    private final ChurchRepository churchRepository;
    private final SecurityUtils securityUtils;
    private final MemberEventOutbox memberEventOutbox;
    private final CredentialProvisioningClient credentialProvisioningClient;
    private final PhoneNumberNormalizer phoneNumberNormalizer;
    private final PlatformTransactionManager transactionManager;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService searchOutboxService;

    @Override
    public MemberResponse getById(Long id) {
        log.info("Getting Member by Id: {}", id);

        securityUtils.assertChurchScope(findById(id,null).getChurch().getId());
        Member member = findById(id, null);

        return MemberMapper.toResponse(member);
    }

    @Override
    public Member findMemberById(Long id) {
        log.info("Finding Member by Id: {}", id);

        return findById(id, null);
    }

    @Override
    @Transactional
    public void deleteMember(Long id) {
        log.info("Deleting Member with id: {}", id);

        Member member = findById(id, null);
        securityUtils.assertChurchScope(member.getChurch().getId());

        member.setDeleted(true);

        Member saved = memberRepository.save(member);
        enqueueMemberDelete(saved);
    }

    @Override
    public MemberCreateResponse saveMember(MemberRequest memberRequest) {
        if (memberRequest == null || memberRequest.getChurchId() == null) {
            throw new com.mikkytrionze.churchmanagement.shared.exception.BadRequestException(
                    "MEMBER_CHURCH_REQUIRED");
        }
        securityUtils.assertChurchScope(memberRequest.getChurchId());
        Church church = churchRepository.findById(memberRequest.getChurchId())
                .orElseThrow(() -> new ResourceNotFoundException("Church", memberRequest.getChurchId()));
        if (!"ACTIVE".equalsIgnoreCase(church.getStatus())) {
            throw new com.mikkytrionze.churchmanagement.shared.exception.BadRequestException(
                    "MEMBER_CHURCH_INACTIVE");
        }
        BaptismStateRules.assertValidState(memberRequest.getIsBaptised(), memberRequest);

        String canonicalTel = canonicalPhone(memberRequest.getTel());
        String username = !canonicalTel.isBlank()
                ? canonicalTel
                : (memberRequest.getEmailAddress() == null ? ""
                        : memberRequest.getEmailAddress().trim().toLowerCase());
        if (username.isBlank()) {
            throw new com.mikkytrionze.churchmanagement.shared.exception.BadRequestException(
                    "VALIDATION_ERROR");
        }
        if (memberRepository.existsByTel(canonicalTel)) {
            throw new ConflictException("MEMBER_PHONE_CONFLICT",
                    "A member with this canonical phone number already exists");
        }

        Member member = Member.builder()
                .tel(canonicalTel)
                .firstName(memberRequest.getFirstName())
                .middleName(memberRequest.getMiddleName())
                .lastName(memberRequest.getLastName())
                .emailAddress(memberRequest.getEmailAddress())
                .gender(Gender.valueOf(memberRequest.getGender().toUpperCase()))
                .isBaptised(memberRequest.getIsBaptised())
                .address(memberRequest.getAddress())
                .church(church)
                .build();

        List<String> roles = List.of(Boolean.TRUE.equals(memberRequest.getIsBaptised())
                ? ERole.MEMBER_BAPTISED.name()
                : ERole.MEMBER_UNBAPTISED.name());

        // Explicit programmatic boundary: the member and its outbox row commit together and
        // before any provisioning call, so auth is never contacted while a transaction is open.
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        CommittedMember committed;
        try {
            committed = template.execute(status -> {
                if (Boolean.TRUE.equals(memberRequest.getIsBaptised())) {
                    BaptismRecord baptismRecord = BaptismRecord.builder()
                            .dateOfBaptism(memberRequest.getDateOfBaptism())
                            .bibleVerse(memberRequest.getBibleVerse())
                            .serialNumber(memberRequest.getSerialNumber())
                            .baptizedBy(memberRequest.getBaptisedBy())
                            .worshipCenter(memberRequest.getWorshipCenter())
                            .remark(memberRequest.getRemark())
                            .build();
                    member.setBaptismRecord(baptismRecordService.save(baptismRecord));
                }
                Member persisted = memberRepository.saveAndFlush(member);
                // Build the response DTO inside the transaction: the church (and its parent) are
                // lazy associations that cannot be initialized once the session closes.
                MemberResponse mapped = MemberMapper.toResponse(persisted);
                enqueueMemberUpsert(persisted);
                MemberEventOutbox.Enqueued outbox = memberEventOutbox.enqueueMemberCreated(
                        persisted.getId(), username, roles);
                return new CommittedMember(persisted, mapped, outbox);
            });
        } catch (DataIntegrityViolationException duplicate) {
            // Two concurrent creates can both pass the existsByTel pre-check; the database
            // unique constraint on members.tel is the arbiter, and the loser must surface the
            // same truthful conflict instead of a generic 500.
            throw new ConflictException("MEMBER_PHONE_CONFLICT",
                    "A member with this canonical phone number already exists");
        }
        if (committed == null) {
            throw new IllegalStateException("Member transaction did not commit");
        }

        // Publish at least once after commit; a broker failure leaves the outbox row PENDING.
        try {
            memberEventOutbox.dispatch(committed.outbox().id());
        } catch (RuntimeException brokerFailure) {
            log.warn("Member outbox dispatch deferred for member {}: {}",
                    committed.member().getId(), brokerFailure.getMessage());
        }

        CredentialProvisioningClient.ProvisionResult result = credentialProvisioningClient
                .provision(committed.member().getId(), username, roles);

        MemberCreateResponse response = MemberCreateResponse.from(committed.response());
        response.setCredentialStatus(result.credentialStatus());
        if ("ISSUED".equals(result.credentialStatus()) && result.temporaryPassword() != null) {
            response.setCredential(new OneTimeCredential(result.username(), result.temporaryPassword(),
                    result.expiresAt()));
        } else if ("FAILED".equals(result.credentialStatus())) {
            response.setCredentialError(new MemberCreateResponse.CredentialError(
                    result.errorCode(), "Credential issuance failed; retry is available"));
        }

        log.info("Saved Member with id: {}", committed.member().getId());
        return response;
    }

    @Override
    @Transactional
    public CredentialStatusResponse retryCredential(Long memberId) {
        Member member = findById(memberId, null);
        securityUtils.assertChurchScope(member.getChurch().getId());
        String username = canonicalPhone(member.getTel());
        if (username.isBlank()) {
            username = member.getEmailAddress() == null ? "" : member.getEmailAddress().trim().toLowerCase();
        }
        List<String> roles = List.of(member.isBaptised()
                ? ERole.MEMBER_BAPTISED.name()
                : ERole.MEMBER_UNBAPTISED.name());
        CredentialProvisioningClient.ProvisionResult result =
                credentialProvisioningClient.provision(memberId, username, roles);
        if ("ISSUED".equals(result.credentialStatus())) {
            // Relink is the single user-updated publisher; api-service never publishes it.
            credentialProvisioningClient.relink(memberId, username);
        }
        return new CredentialStatusResponse(memberId, member.getUserId(), result.credentialStatus());
    }

    private String canonicalPhone(String raw) {
        if (raw == null) return "";
        try {
            return phoneNumberNormalizer.normalize(raw);
        } catch (IllegalArgumentException invalid) {
            throw new com.mikkytrionze.churchmanagement.shared.exception.BadRequestException(
                    "VALIDATION_ERROR");
        }
    }

    private record CommittedMember(Member member, MemberResponse response,
                                   MemberEventOutbox.Enqueued outbox) {
    }

    @Override
    @Transactional
    public MemberResponse updateMember(Long id, UpdateMemberRequest memberRequest) {
        Member savedMember = findById(id, null);

        // Validate state and scope before any field is changed so rejected transitions
        // cannot leave a partially mutated aggregate behind.
        BaptismStateRules.assertValidState(memberRequest.getIsBaptised(), memberRequest);
        securityUtils.assertChurchScope(savedMember.getChurch().getId());
        if (memberRequest.getChurchId() != null) {
            securityUtils.assertChurchScope(memberRequest.getChurchId());
        }

        savedMember.setBaptised(BaptismStateRules.isBaptised(memberRequest.getIsBaptised()));
        savedMember.setGender(Gender.valueOf(memberRequest.getGender()));
        savedMember.setFirstName(memberRequest.getFirstName());
        savedMember.setLastName(memberRequest.getLastName());
        savedMember.setMiddleName(memberRequest.getMiddleName());
        savedMember.setAddress(memberRequest.getAddress());

        if (memberRequest.getChurchId() != null) {
            Church church = churchRepository.findById(memberRequest.getChurchId())
                    .orElseThrow(() -> new ResourceNotFoundException("Church", memberRequest.getChurchId()));
            savedMember.setChurch(church);
        }

        if (BaptismStateRules.isBaptised(memberRequest.getIsBaptised())) {
            BaptismRecord existing = savedMember.getBaptismRecord();
            BaptismRecord baptismRecord = getBaptismRecord(memberRequest, existing);
            if (existing == null || existing.getId() == null) {
                savedMember.setBaptismRecord(baptismRecordService.save(baptismRecord));
            } else {
                savedMember.setBaptismRecord(baptismRecordService.update(existing.getId(), baptismRecord));
            }
        } else {
            savedMember.setBaptismRecord(null);
        }

        Member updatedMember = memberRepository.save(savedMember);
        enqueueMemberUpsert(updatedMember);

        return MemberMapper.toResponse(updatedMember);
    }

    @Override
    public Page<MemberResponse> getAllMembers(Pageable pageable) {
        return getAllMembers(pageable, null);
    }

    @Override
    public Page<MemberResponse> getAllMembers(Pageable pageable, Boolean baptised) {
        log.info("Fetching members based on: {}, baptised: {}", pageable, baptised);

        Page<Member> members;
        if (securityUtils.isSuperAdmin()) {
            members = baptised == null
                    ? memberRepository.findAll(pageable)
                    : memberRepository.findAllByIsBaptised(baptised, pageable);
        } else {
            Set<Long> scopedChurchIds = securityUtils.getScopedChurchIds();
            if (scopedChurchIds.isEmpty()) {
                return new PageImpl<Member>(List.of(), pageable, 0).map(MemberMapper::toResponse);
            }
            members = baptised == null
                    ? memberRepository.findAllByChurchIdIn(scopedChurchIds, pageable)
                    : memberRepository.findAllByChurchIdInAndIsBaptised(scopedChurchIds, baptised, pageable);
        }

        return members.map(MemberMapper::toResponse);
    }

    @Override
    public Page<MemberResponse> getAllChurchMembers(Long churchId, Pageable pageable) {
        return getAllChurchMembers(churchId, pageable, null);
    }

    @Override
    public Page<MemberResponse> getAllChurchMembers(Long churchId, Pageable pageable, Boolean baptised) {
        log.info("Fetching members of church {} with page: {}, baptised: {}", churchId, pageable, baptised);

        securityUtils.assertChurchScope(churchId);
        Page<Member> churchMembers = baptised == null
                ? memberRepository.findAllByChurchId(churchId, pageable)
                : memberRepository.findAllByChurchIdAndIsBaptised(churchId, baptised, pageable);

        return churchMembers.map(MemberMapper::toResponse);
    }

    @Override
    public MemberResponse getChurchMember(Long churchId, Long memberId) {
        log.info("Getting church member with id: {} from church with id: {}", memberId, churchId);

        securityUtils.assertChurchScope(churchId);
        Member member = findById(memberId, churchId);

        return MemberMapper.toResponse(member);
    }

    @Override
    public Page<MemberResponse> fetchProspectiveAdmins(Long churchId, Pageable pageable) {
        log.info("Fetching prospective admins for church id: {}", churchId);

        securityUtils.assertChurchScope(churchId);
        Page<Member> churchAdmins = this.memberRepository.findAllByChurchIdAndUserTypeChurchAdmin(churchId, pageable);

        return churchAdmins.map(MemberMapper::toResponse);
    }

    @Override
    public void processUserUpdatedEvent(UserUpdatedEvent userUpdatedEvent) {
        log.info("Updating the member based on user event");

        // 1. Fetch the member
        String exception = String.format("Member with id: %s not found!", userUpdatedEvent.getMemberId());
        Member member = this.memberRepository
                .findById(userUpdatedEvent.getMemberId())
                .orElseThrow(() -> new ResourceNotFoundException(exception));

        // 2. Update the member
        member.setUserId(userUpdatedEvent.getUserId());
        this.memberRepository.saveAndFlush(member);
    }

    @Override
    public Page<MemberResponse> searchMembers(String query, Pageable pageable) {
        return searchMembers(query, pageable, null);
    }

    @Override
    public Page<MemberResponse> searchMembers(String query, Pageable pageable, Boolean baptised) {
        Church church = securityUtils.getLoggedInUserChurch();

        return baptised == null
                ? memberRepository.findByChurchIdAndName(church.getId(), query, pageable).map(MemberMapper::toResponse)
                : memberRepository.findByChurchIdAndNameAndIsBaptised(church.getId(), query, baptised, pageable)
                        .map(MemberMapper::toResponse);
    }

    private static @NonNull BaptismRecord getBaptismRecord(UpdateMemberRequest memberRequest, BaptismRecord baptismRecord) {
        BaptismRecord br = baptismRecord != null ? baptismRecord : new BaptismRecord();
        br.setWorshipCenter(memberRequest.getWorshipCenter());
        br.setDateOfBaptism(memberRequest.getDateOfBaptism());
        br.setSerialNumber(memberRequest.getSerialNumber());
        br.setBibleVerse(memberRequest.getBibleVerse());
        br.setBaptizedBy(memberRequest.getBaptisedBy());
        br.setRemark(memberRequest.getRemark());
        return br;
    }

    private Member findById(Long id, Long churchId) throws IllegalArgumentException, ResourceNotFoundException {
        if (id == null || id <= 0) {
            throw new IllegalArgumentException("Id is required!");
        }

        Member member = memberRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Member", id));

        if (churchId != null && churchId > 0 && !churchId.equals(member.getChurch().getId())) {
            throw new ResourceNotFoundException("Member", id);
        }

        return member;
    }

    @Override
    @Transactional
    public MemberResponse registerMember(String baptismalNumber, Boolean isBaptised, Long churchId) {
        securityUtils.assertChurchScope(churchId);

        // Validate baptismal number uniqueness against Member.tel
        if (baptismalNumber != null && !baptismalNumber.isEmpty() && memberRepository.existsByTel(baptismalNumber)) {
            log.error("Duplicate baptismal number: {}", baptismalNumber);
            throw new DuplicateResourceException("Baptismal number already exists: " + baptismalNumber);
        }

        // Create church lookup
        Church church = churchRepository.findById(churchId)
                .orElseThrow(() -> new ResourceNotFoundException("Church", churchId));

        // Create Member record
        Member member = Member.builder()
                .tel(baptismalNumber)
                .isBaptised(isBaptised)
                .church(church)
                .build();

        if (Boolean.TRUE.equals(isBaptised)) {
            if (baptismalNumber == null || baptismalNumber.isBlank()) throw new IllegalArgumentException("Baptised member requires baptismal number");
            BaptismRecord baptismRecord = BaptismRecord.builder()
                    .serialNumber(Integer.parseInt(baptismalNumber))
                    .build();
            member.setBaptismRecord(baptismRecordService.save(baptismRecord));
        }

        Member savedMember = memberRepository.save(member);
        enqueueMemberUpsert(savedMember);

        log.info("Registered Member with id: {}", savedMember.getId());
        return MemberMapper.toResponse(savedMember);
    }

    private void enqueueMemberUpsert(Member member) {
        if (searchOutboxService != null) {
            searchOutboxService.enqueueUpsert(
                    com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType.MEMBER,
                    member.getId(),
                    memberVersion(member),
                    org.slf4j.MDC.get("correlationId"));
        }
    }

    private void enqueueMemberDelete(Member member) {
        if (searchOutboxService != null) {
            searchOutboxService.enqueueDelete(
                    com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType.MEMBER,
                    member.getId(),
                    memberVersion(member),
                    org.slf4j.MDC.get("correlationId"));
        }
    }

    private long memberVersion(Member member) {
        java.time.LocalDateTime timestamp = member.getUpdatedAt() != null
                ? member.getUpdatedAt()
                : member.getCreatedAt();
        return timestamp == null
                ? System.currentTimeMillis()
                : timestamp.toInstant(java.time.ZoneOffset.UTC).toEpochMilli();
    }
}
