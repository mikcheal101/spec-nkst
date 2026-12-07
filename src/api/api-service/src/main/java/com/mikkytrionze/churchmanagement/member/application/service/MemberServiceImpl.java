package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.member.api.request.MemberRequest;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.api.response.AccountDirectoryResponse;
import com.mikkytrionze.churchmanagement.member.api.response.CredentialStatusResponse;
import com.mikkytrionze.churchmanagement.member.api.response.DirectoryChurch;
import com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse;
import com.mikkytrionze.churchmanagement.member.api.response.MemberDirectoryResponse;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.api.response.OneTimeCredential;
import com.mikkytrionze.churchmanagement.member.application.mapper.MemberDirectoryMapper;
import com.mikkytrionze.churchmanagement.member.application.mapper.MemberMapper;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.directory.IdentityDirectoryClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.BaptismRecord;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismStateRules;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import com.mikkytrionze.role.application.dto.ERole;
import com.mikkytrionze.role.application.dto.UserUpdatedEvent;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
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
    private final JdbcTemplate jdbcTemplate;
    private final SelfTargetGuard selfTargetGuard;
    private final SecurityDenialAuditService denialAuditService;
    private final IdentityDirectoryClient identityDirectoryClient;
    private final UserChurchScopeRepository userChurchScopeRepository;
    private final SubChurchAdminAssignmentRepository assignmentRepository;
    private final com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository deaconRepository;
    private final com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository elderRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService searchOutboxService;

    @Override
    public MemberResponse getById(Long id) {
        log.info("Getting Member by Id: {}", id);

        Member member = findById(id, null);
        assertMemberReadable(member, "MEMBER_READ");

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

        // A1 precedence: self-target is decided before any scope lookup or mutation.
        selfTargetGuard.assertNotSelfMember(id);
        Member member = findById(id, null);
        assertMemberWritable(member, "MEMBER_DELETE");

        // T135/T145 product decision (FR-117): soft-delete only flips the
        // visibility flag and never clears the canonical contact columns. The
        // database uniques on canonical_tel/canonical_email cover every row
        // including soft-deleted ones (MySQL/MariaDB have no partial unique
        // index), so contact identity is never recycled: reusing a deleted
        // member's phone/email is rejected with the exact conflict signal by
        // the deleted-inclusive pre-checks, and re-registration must use a new
        // contact.
        member.setDeleted(true);
        // A deleted member can never remain a church administrator; the role rows are removed
        // below so the scoped deacon/elder lists stop returning them as well.
        member.setAdmin(Boolean.FALSE);

        Member saved = memberRepository.save(member);
        // Role rows are hard-deleted: a soft-deleted member must not keep a deacon/elder row that
        // the scoped lists or auth role sync can still read.
        deaconRepository.findByMemberId(saved.getId()).ifPresent(deaconRepository::delete);
        elderRepository.findByMemberId(saved.getId()).ifPresent(elderRepository::delete);
        enqueueMemberDelete(saved);

        // Offboarding is published after commit so auth never disables an account for a delete
        // that rolled back. A broker failure leaves the row PENDING for the relay.
        MemberEventOutbox.Enqueued deleted = memberEventOutbox.enqueueMemberDeleted(
                saved.getId(), saved.getUserId(), saved.getTel());
        dispatchAfterCommit(deleted.id());
    }

    private void dispatchAfterCommit(Long outboxId) {
        if (outboxId == null) return;
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        memberEventOutbox.dispatch(outboxId);
                    } catch (RuntimeException brokerFailure) {
                        log.warn("Member outbox dispatch deferred for event {}: {}",
                                outboxId, brokerFailure.getMessage());
                    }
                }
            });
        } else {
            try {
                memberEventOutbox.dispatch(outboxId);
            } catch (RuntimeException brokerFailure) {
                log.warn("Member outbox dispatch deferred for event {}: {}", outboxId,
                        brokerFailure.getMessage());
            }
        }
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
        String canonicalEmail = canonicalEmail(memberRequest.getEmailAddress());
        String username = !canonicalTel.isBlank()
                ? canonicalTel
                : canonicalEmail;
        if (username.isBlank()) {
            throw new com.mikkytrionze.churchmanagement.shared.exception.BadRequestException(
                    "VALIDATION_ERROR");
        }
        // T119 (FR-121): global canonical uniqueness pre-check on both contacts. The
        // database uniques on canonical_tel/canonical_email arbitrate the residual race
        // and the catch below attributes the loser to the exact signal.
        // T145 product decision (FR-117): deleted contacts never free. The
        // production target (MySQL/MariaDB) has no partial unique index, so the
        // database uniques — and therefore this pre-check — cover every row
        // including soft-deleted ones; re-registration must use a new contact.
        // The canonical legs are deleted-inclusive JDBC lookups (a fixed column
        // name is interpolated, never client input) because derived repository
        // checks inherit the {@code deleted = false} entity restriction and
        // would let a deleted-held contact pass the check only to fail at
        // flush. The literal {@code existsByTel} leg stays as a backstop for
        // legacy rows whose canonical column is still null. The residual race
        // is attributed by {@link #attributeCreateConflict} below.
        if (!canonicalTel.isBlank() && (memberRepository.existsByTel(canonicalTel)
                || canonicalTakenByAnyone("canonical_tel", canonicalTel))) {
            throw new ConflictException("MEMBER_PHONE_CONFLICT",
                    "A member with this canonical phone number already exists");
        }
        if (!canonicalEmail.isBlank() && canonicalTakenByAnyone("canonical_email", canonicalEmail)) {
            throw new ConflictException("MEMBER_EMAIL_CONFLICT",
                    "A member with this canonical email address already exists");
        }

        Member member = Member.builder()
                .tel(canonicalTel)
                .firstName(memberRequest.getFirstName())
                .middleName(memberRequest.getMiddleName())
                .lastName(memberRequest.getLastName())
                .emailAddress(canonicalEmail.isBlank() ? null : canonicalEmail)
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
            // T119 (FR-121): two concurrent creates can both pass the exists pre-checks; the
            // database unique constraints on members canonical columns are the arbiter, and
            // the loser must surface the exact truthful signal (phone vs email) instead of
            // a fixed phone conflict or a generic 500.
            throw attributeCreateConflict(duplicate, canonicalTel, canonicalEmail);
        }
        if (committed == null) {
            throw new IllegalStateException("Member transaction did not commit");
        }

        // Provision the auth account before publishing the member-created event. The auth
        // consumer links the member by looking the account up with a short bounded retry, so
        // publishing first races a slow provisioning call and can drop the link permanently.
        CredentialProvisioningClient.ProvisionResult result = credentialProvisioningClient
                .provision(committed.member().getId(), username, roles);

        if ("ACCOUNT_LINK_REQUIRES_VERIFICATION".equals(result.errorCode())) {
            // Never auto-link an existing account by phone/email. Cancel the queued member-created
            // event so the retry relay cannot attach the account later.
            memberEventOutbox.cancel(committed.outbox().id(), "ACCOUNT_LINK_REQUIRES_VERIFICATION");
            throw new ConflictException("ACCOUNT_LINK_REQUIRES_VERIFICATION",
                    "An account already exists for this phone/email and requires ownership verification");
        }

        // Publish at least once after commit; a broker failure leaves the outbox row PENDING.
        try {
            memberEventOutbox.dispatch(committed.outbox().id());
        } catch (RuntimeException brokerFailure) {
            log.warn("Member outbox dispatch deferred for member {}: {}",
                    committed.member().getId(), brokerFailure.getMessage());
        }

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
    // Intentionally NOT transactional: the credential call is remote HTTP and must not pin a
    // database connection (or hold a transaction open) for the duration of the network call.
    public CredentialStatusResponse retryCredential(Long memberId) {
        if (memberId == null || memberId <= 0) {
            throw new IllegalArgumentException("Id is required!");
        }
        Member member = memberRepository.findWithChurchById(memberId)
                .orElseThrow(() -> new ResourceNotFoundException("Member", memberId));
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

    private static String canonicalEmail(String raw) {
        if (raw == null) return "";
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * T145 (019-member-mobile-onboarding, FR-117/FR-121): deleted-inclusive
     * canonical existence check for the admin-create path. The database unique
     * constraints on the canonical columns cover every row including
     * soft-deleted ones (no partial-index alternative on MySQL/MariaDB), so
     * the pre-check must see them too — otherwise a deleted-held contact
     * passes here and only fails at flush. A fixed column name from the two
     * constants above is interpolated (never client input). Derived repository
     * checks cannot be used: they inherit the {@code deleted = false} entity
     * restriction.
     */
    private boolean canonicalTakenByAnyone(String column, String value) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM members WHERE " + column + " = ?",
                Integer.class, value);
        return count != null && count > 0;
    }

    /**
     * T119 (019-member-mobile-onboarding, FR-121): attributes an admin-create unique
     * violation to the exact conflicting contact. The fired constraint name is
     * authoritative (H2 reports the named constraint/index, MySQL the key name); an
     * unrecognised violation keeps the historical {@code MEMBER_PHONE_CONFLICT} signal
     * rather than escaping as a shapeless 409.
     *
     * <p>Package-visible for tests.
     */
    static ConflictException attributeCreateConflict(DataIntegrityViolationException duplicate,
            String canonicalTel, String canonicalEmail) {
        String hint = createConflictHint(duplicate);
        if ("email".equals(hint)) {
            return new ConflictException("MEMBER_EMAIL_CONFLICT",
                    "A member with this canonical email address already exists");
        }
        return new ConflictException("MEMBER_PHONE_CONFLICT",
                "A member with this canonical phone number already exists");
    }

    /**
     * T119: reads the fired constraint name from the database error text. Matching is
     * case-insensitive and canonical names are tested before the {@code tel} substring
     * they contain.
     *
     * <p>Package-visible for tests.
     */
    static String createConflictHint(DataIntegrityViolationException duplicate) {
        Throwable specific = duplicate.getMostSpecificCause();
        String raw = (specific != null ? String.valueOf(specific.getMessage())
                : String.valueOf(duplicate.getMessage())).toLowerCase(Locale.ROOT);
        if (raw.contains("canonical_tel")) {
            return "phone";
        }
        if (raw.contains("canonical_email")) {
            return "email";
        }
        if (raw.contains("email_address")) {
            return "email";
        }
        if (raw.contains("members(tel") || raw.contains("members (tel")
                || raw.contains("`tel`") || raw.contains("'tel'")) {
            return "phone";
        }
        return null;
    }

    private record CommittedMember(Member member, MemberResponse response,
                                   MemberEventOutbox.Enqueued outbox) {
    }

    @Override
    @Transactional
    public MemberResponse updateMember(Long id, UpdateMemberRequest memberRequest) {
        // A1 precedence: self-target is decided before the record load, scope, or any field change.
        selfTargetGuard.assertNotSelfMember(id);
        Member savedMember = findById(id, null);

        // Validate state before any field is changed so rejected transitions cannot leave a
        // partially mutated aggregate behind.
        BaptismStateRules.assertValidState(memberRequest.getIsBaptised(), memberRequest);
        assertMemberWritable(savedMember, "MEMBER_UPDATE");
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
            syncRoleRowsToMemberChurch(savedMember, church);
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
        // T120 (SC-004): the unscoped findAll/findAllByIsBaptised reads run only for a super
        // admin, who is unrestricted by definition. Every other caller is filtered in the
        // database by getScopedChurchIds(); see MemberRepository for the per-query contract.
        if (securityUtils.isSuperAdmin()) {
            members = baptised == null
                    ? memberRepository.findAll(pageable)
                    : memberRepository.findAllByIsBaptised(baptised, pageable);
        } else {
            Set<Long> scopedChurchIds = securityUtils.getScopedChurchIds();
            if (scopedChurchIds.isEmpty()) {
                return new PageImpl<Member>(List.of(), pageable, 0).map(MemberMapper::toResponse);
            }
            Long excludeMemberId = managementSelfMemberId();
            members = baptised == null
                    ? memberRepository.findAllByChurchIdInExcluding(scopedChurchIds, excludeMemberId, pageable)
                    : memberRepository.findAllByChurchIdInAndIsBaptisedExcluding(scopedChurchIds, baptised, excludeMemberId, pageable);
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

        // Read path: use the same resolved scope as /members, including the read-only viewer's
        // own-church fallback. Write paths keep the stricter assertChurchScope check.
        if (!isChurchVisible(churchId)) {
            throw new org.springframework.security.access.AccessDeniedException("Church scope denied");
        }
        Long excludeMemberId = managementSelfMemberId();
        Page<Member> churchMembers = baptised == null
                ? memberRepository.findAllByChurchIdExcluding(churchId, excludeMemberId, pageable)
                : memberRepository.findAllByChurchIdAndIsBaptisedExcluding(churchId, baptised, excludeMemberId, pageable);

        return churchMembers.map(MemberMapper::toResponse);
    }

    @Override
    @Deprecated(forRemoval = false)
    public MemberResponse getChurchMember(Long churchId, Long memberId) {
        log.info("Getting deprecated church member with id: {} from church with id: {}", memberId, churchId);

        // The deprecated route now matches GET /members/{id}: an out-of-scope church or member
        // is the same non-disclosing 404 instead of the old 403 church-scope response.
        if (!isChurchVisible(churchId)) {
            throw new ResourceNotFoundException("Member", memberId);
        }
        if (memberId == null || memberId <= 0) {
            throw new IllegalArgumentException("Id is required!");
        }
        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new ResourceNotFoundException("Member", memberId));
        if (member.getChurch() == null || !churchId.equals(member.getChurch().getId())) {
            throw new ResourceNotFoundException("Member", memberId);
        }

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
        String effectiveQuery = query == null ? "" : query.trim();
        // A super admin has no member row, so resolving "the logged-in user's church" would throw
        // and break timeout reconciliation for global operators. Super admins search every church.
        // T120 (SC-004): the unscoped searchAll/searchAllByIsBaptised reads run only here for
        // a super admin; scoped callers use the searchByChurchIdIn... variants below.
        if (securityUtils.isSuperAdmin()) {
            return baptised == null
                    ? memberRepository.searchAll(effectiveQuery, pageable).map(MemberMapper::toResponse)
                    : memberRepository.searchAllByIsBaptised(effectiveQuery, baptised, pageable)
                            .map(MemberMapper::toResponse);
        }
        Set<Long> scopedChurchIds = securityUtils.getScopedChurchIds();
        if (scopedChurchIds.isEmpty()) {
            return new PageImpl<Member>(List.of(), pageable, 0).map(MemberMapper::toResponse);
        }
        Long excludeMemberId = managementSelfMemberId();

        return baptised == null
                ? memberRepository.searchByChurchIdInExcluding(scopedChurchIds, effectiveQuery, excludeMemberId, pageable)
                        .map(MemberMapper::toResponse)
                : memberRepository.searchByChurchIdInAndIsBaptisedExcluding(scopedChurchIds, effectiveQuery, baptised, excludeMemberId, pageable)
                        .map(MemberMapper::toResponse);
    }

    @Override
    public MemberDirectoryResponse getDirectory(Long id) {
        if (id == null || id <= 0) {
            throw new IllegalArgumentException("Id is required!");
        }
        Member member = memberRepository.findWithChurchById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Member", id));
        if (member.getChurch() == null || !isChurchVisible(member.getChurch().getId())) {
            denyMemberScope(id, "MEMBER_READ");
        }
        return MemberDirectoryMapper.toResponse(member);
    }

    @Override
    public AccountDirectoryResponse getDirectoryByUser(Long userId) {
        if (userId == null || userId <= 0) {
            throw new IllegalArgumentException("Id is required!");
        }
        List<Long> affiliationIds = affiliationChurchIds(userId);
        Long authorizedChurchId = affiliationIds.stream()
                .filter(this::isChurchVisible)
                .findFirst()
                .orElse(null);
        // A super admin has no member row and often no church affiliation at all. Denying that
        // account would make the account directory unusable for the exact operator who governs
        // every church, so the identity projection is returned with an empty church instead.
        if (authorizedChurchId == null && !securityUtils.isSuperAdmin()) {
            denyMemberScope(userId, "MEMBER_READ");
        }
        DirectoryChurch directoryChurch = null;
        if (authorizedChurchId != null) {
            Church church = churchRepository.findById(authorizedChurchId)
                    .orElseThrow(() -> new ResourceNotFoundException("Member", userId));
            directoryChurch = DirectoryChurch.builder()
                    .id(church.getId())
                    .name(church.getName())
                    .address(church.getAddress())
                    .build();
        }
        IdentityDirectoryClient.DirectoryIdentity identity = identityDirectoryClient.find(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Member", userId));
        return AccountDirectoryResponse.builder()
                .userId(identity.userId())
                .username(identity.username())
                .fullName(identity.fullName())
                .email(identity.email())
                .phoneNumber(identity.phoneNumber())
                .church(directoryChurch)
                .readOnly(true)
                .build();
    }

    /** Active assignment affiliation first, then explicit scopes, deterministically ordered. */
    private List<Long> affiliationChurchIds(Long userId) {
        List<Long> ids = new java.util.ArrayList<>();
        assignmentRepository.findByAssigneeUserIdAndStatus(userId, SubChurchAdminAssignment.Status.ACTIVE)
                .stream()
                .filter(assignment -> assignment.getChurch() != null && assignment.getChurch().getId() != null)
                .map(assignment -> assignment.getChurch().getId())
                .sorted()
                .forEach(ids::add);
        userChurchScopeRepository.findByUserId(userId)
                .stream()
                .filter(scope -> scope.getChurch() != null && scope.getChurch().getId() != null)
                .map(scope -> scope.getChurch().getId())
                .filter(id -> !ids.contains(id))
                .sorted()
                .forEach(ids::add);
        return ids;
    }

    private boolean isChurchVisible(Long churchId) {
        if (churchId == null) return false;
        if (securityUtils.isSuperAdmin()) return true;
        return securityUtils.getScopedChurchIds().contains(churchId);
    }

    /** Self row is excluded only for a non-super-admin management viewer with a member row. */
    private Long managementSelfMemberId() {
        if (securityUtils.isSuperAdmin() || !securityUtils.isManagementViewer()) {
            return null;
        }
        Member actor = securityUtils.getCurrentMemberOrNull();
        return actor == null ? null : actor.getId();
    }

    /**
     * The member's church is authoritative for scope. Keep the deacon/elder copies aligned when
     * a member moves so a later list, detail, or update cannot use a stale church.
     */
    private void syncRoleRowsToMemberChurch(Member member, Church church) {
        if (member == null || member.getId() == null || church == null) {
            return;
        }
        deaconRepository.findByMemberId(member.getId()).ifPresent(deacon -> {
            deacon.setChurch(church);
            deaconRepository.save(deacon);
        });
        elderRepository.findByMemberId(member.getId()).ifPresent(elder -> {
            elder.setChurch(church);
            elderRepository.save(elder);
        });
    }

    /** Read path: super-admin bypass plus the read-only viewer's own-church fallback. */
    private void assertMemberReadable(Member member, String action) {
        if (member.getChurch() == null || !isChurchVisible(member.getChurch().getId())) {
            denyMemberScope(member.getId(), action);
        }
    }

    /** Write path: requires an explicit/administered scope, never the read-only fallback. */
    private void assertMemberWritable(Member member, String action) {
        if (member.getChurch() == null || !securityUtils.hasChurchScope(member.getChurch().getId(), true)) {
            denyMemberScope(member.getId(), action);
        }
    }

    private void denyMemberScope(Long memberId, String action) {
        denialAuditService.recordDenied(action, "MEMBER",
                memberId == null ? null : String.valueOf(memberId), "MEMBER_OUTSIDE_SCOPE");
        throw new ResourceNotFoundException("Member", memberId);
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
