package com.mikkytrionze.churchmanagement.deacon.application.service;

import com.mikkytrionze.deacon.application.dto.DeaconCreatedEvent;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.deacon.api.request.MakeDeaconRequest;
import com.mikkytrionze.churchmanagement.deacon.domain.gateway.DeaconEventPublisher;
import com.mikkytrionze.churchmanagement.deacon.domain.model.Deacon;
import com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository;
import com.mikkytrionze.churchmanagement.deacon.domain.service.DeaconService;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.api.response.RoleHolderPage;
import com.mikkytrionze.churchmanagement.member.api.response.RoleHolderResponse;
import com.mikkytrionze.churchmanagement.member.application.mapper.MemberMapper;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.BaptismRecord;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismStateRules;
import com.mikkytrionze.churchmanagement.shared.audit.RoleAssignmentProvenanceService;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.exception.DuplicateResourceException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class DeaconServiceImpl implements DeaconService {

    private final DeaconRepository deaconRepository;
    private final MemberRepository memberRepository;
    private final SecurityUtils securityUtils;
    private final ChurchRepository churchRepository;
    private final BaptismRecordService baptismRecordService;
    private final SelfTargetGuard selfTargetGuard;
    private final SecurityDenialAuditService denialAuditService;
    private final RoleAssignmentProvenanceService provenanceService;

     private final DeaconEventPublisher deaconEventPublisher;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService searchOutboxService;


    @Override
    public RoleHolderPage fetchDeacons(Pageable pageable) {
        log.info("Fetching deacons for the caller's resolved scope");

        Page<Member> deacons;
        if (securityUtils.isSuperAdmin()) {
            deacons = deaconRepository.findAll(pageable).map(Deacon::getMember);
        } else {
            Set<Long> scopedChurchIds = securityUtils.getScopedChurchIds();
            if (scopedChurchIds.isEmpty()) {
                return toRoleHolderPage(new PageImpl<>(List.of(), pageable, 0));
            }
            deacons = deaconRepository.findAllByChurchIdIn(scopedChurchIds, pageable);
        }

        return toRoleHolderPage(deacons);
    }

    @Override
    public Page<MemberResponse> searchProspectiveDeacons(String query, Pageable pageable) {
        log.info("Searching prospective deacons for the caller's resolved scope with query: '{}'", query);

        Page<Member> prospectiveMembers;
        if (securityUtils.isSuperAdmin()) {
            prospectiveMembers = deaconRepository.searchEligibleMembersGlobal(
                    query == null ? "" : query.trim(), pageable);
        } else {
            Set<Long> scopedChurchIds = securityUtils.getScopedChurchIds();
            if (scopedChurchIds.isEmpty()) {
                return new PageImpl<>(List.of(), pageable, 0);
            }
            prospectiveMembers = deaconRepository.searchEligibleMembersInScope(scopedChurchIds, query, pageable);
        }

        return prospectiveMembers.map(MemberMapper::toResponse);
    }

    @Override
    public MemberResponse getDeacon(Long id) throws ResourceNotFoundException {
        log.info("Fetching deacon with ID: {}", id);

        Member deacon;
        if (securityUtils.isSuperAdmin()) {
            deacon = deaconRepository.findByMemberId(id)
                    .map(Deacon::getMember)
                    .orElseThrow(() -> new ResourceNotFoundException("Deacon not found!"));
        } else {
            Set<Long> scopedChurchIds = securityUtils.getScopedChurchIds();
            if (scopedChurchIds.isEmpty()) {
                throw new ResourceNotFoundException("Deacon not found!");
            }
            deacon = deaconRepository.findByChurchIdIn(scopedChurchIds, id)
                    .orElseThrow(() -> new ResourceNotFoundException("Deacon not found!"));
        }

        return MemberMapper.toResponse(deacon);
    }

    @Override
    @Transactional
    public Boolean createDeacon(MakeDeaconRequest makeDeaconRequest) throws DuplicateResourceException, ResourceNotFoundException {
        log.info("Processing request to promote member {} to deacon", makeDeaconRequest.getMemberId());

        // 1. Check if the member exists
        Member member = memberRepository.findById(makeDeaconRequest.getMemberId())
                .orElseThrow(() -> new ResourceNotFoundException("Deacon", makeDeaconRequestSafe(makeDeaconRequest)));

        // 2. Self-role precedence: deny before any duplicate check, save, outbox, or event.
        selfTargetGuard.assertNotSelfRoleChange(member.getUserId(), member.getId(), "DEACON");
        securityUtils.assertChurchScope(member.getChurch().getId());

        // 3. Confirm if the member is already a deacon in any church. The role belongs to the
        // person, not the church row, so a member move must not allow a duplicate role.
        deaconRepository.findByMemberId(member.getId())
                .ifPresent(d -> {
                    throw new DuplicateResourceException("Member is already a deacon!");
                });

        // 4. Create and save the new Deacon record
        var newDeacon = Deacon.builder()
                .member(member)
                .church(member.getChurch())
                .build();

        var savedDeacon = deaconRepository.save(newDeacon);
        enqueueMember(savedDeacon.getMember());
        provenanceService.recordAssigned(securityUtils.getCurrentUserIdOrNull(),
                currentActorName(), savedDeacon.getMember().getUserId());

        // 5. Publish only after commit: a rollback must never leave auth with a DEACON role that
        // has no backing row. Accountless members still emit an event; auth defers the grant.
        DeaconCreatedEvent createdEvent = DeaconCreatedEvent.builder()
                .deaconId(savedDeacon.getId())
                .memberId(savedDeacon.getMember().getId())
                .userId(savedDeacon.getMember().getUserId())
                .activate(true)
                .build();
        publishAfterCommit(() -> deaconEventPublisher.publishDeaconCreated(createdEvent));

        log.info("Member {} successfully promoted to deacon", member.getId());
        return true;
    }

    /** Runs the broker publish after the surrounding transaction commits, never before. */
    private void publishAfterCommit(Runnable publish) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    publish.run();
                }
            });
        } else {
            publish.run();
        }
    }

    private void enqueueMember(Member member) {
        if (searchOutboxService != null && member != null) {
            searchOutboxService.enqueueUpsert(
                    com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType.MEMBER,
                    member.getId(), System.currentTimeMillis(), org.slf4j.MDC.get("correlationId"));
        }
    }

    private RoleHolderPage toRoleHolderPage(Page<? extends Member> page) {
        List<MemberResponse> rows = page.getContent().stream().map(MemberMapper::toResponse).toList();
        Map<String, String> provenance = provenanceService.provenanceFor(
                rows.stream().map(MemberResponse::getUserId).toList());
        List<RoleHolderResponse> content = rows.stream()
                .map(row -> RoleHolderResponse.from(row, provenance.getOrDefault(
                        String.valueOf(row.getUserId()), RoleAssignmentProvenanceService.UNVERIFIED)))
                .toList();
        return new RoleHolderPage(content, page.getPageable(), page.getTotalElements());
    }

    private String currentActorName() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null ? "unknown" : authentication.getName();
    }

    @Transactional
    public MemberResponse updateDeacon(final Long id, final UpdateMemberRequest deaconRequest) throws ResourceNotFoundException {
        // 1. Load by id, not by a single-church lookup: a deacon may live in a second managed church.
        var deacon = deaconRepository.findByMemberId(id)
                .orElseThrow(() -> new ResourceNotFoundException("Deacon", id));

        // 2. A1 precedence: self-target is decided before the scope check.
        var member = deacon.getMember();
        selfTargetGuard.assertNotSelfMember(member.getId());

        // 3. Non-self targets must be in the caller's manageable scope; out-of-scope is a 404.
        // The member's current church is authoritative; the deacon row's copied church can be
        // stale after a member move and must not widen the caller's scope.
        Long targetChurchId = member.getChurch() != null ? member.getChurch().getId() : null;
        if (targetChurchId == null || !securityUtils.hasChurchScope(targetChurchId, true)) {
            denialAuditService.recordDenied("DEACON_UPDATE", "MEMBER",
                    String.valueOf(member.getId()), "MEMBER_OUTSIDE_SCOPE");
            throw new ResourceNotFoundException("Deacon", id);
        }

        BaptismStateRules.assertValidState(deaconRequest.getIsBaptised(), deaconRequest);
        if (deaconRequest.getChurchId() != null) {
            securityUtils.assertChurchScope(deaconRequest.getChurchId());
        }

        member.setBaptised(BaptismStateRules.isBaptised(deaconRequest.getIsBaptised()));
        member.setGender(Gender.valueOf(deaconRequest.getGender()));
        member.setFirstName(deaconRequest.getFirstName());
        member.setLastName(deaconRequest.getLastName());
        member.setMiddleName(deaconRequest.getMiddleName());
        member.setAddress(deaconRequest.getAddress());

        if (deaconRequest.getChurchId() != null) {
            Church church = churchRepository.findById(deaconRequest.getChurchId())
                    .orElseThrow(() -> new ResourceNotFoundException("Church", deaconRequest.getChurchId()));
            member.setChurch(church);
            // Keep the role row aligned with the authoritative member church so later scope
            // checks and list queries cannot drift.
            deacon.setChurch(church);
            deaconRepository.save(deacon);
        }

        if (BaptismStateRules.isBaptised(deaconRequest.getIsBaptised())) {
            BaptismRecord existing = member.getBaptismRecord();
            BaptismRecord baptismRecord = getBaptismRecord(deaconRequest, existing);
            if (existing == null || existing.getId() == null) {
                member.setBaptismRecord(baptismRecordService.save(baptismRecord));
            } else {
                member.setBaptismRecord(baptismRecordService.update(existing.getId(), baptismRecord));
            }
        } else {
            member.setBaptismRecord(null);
        }

        Member updatedMember = memberRepository.save(member);
        enqueueMember(updatedMember);

        return MemberMapper.toResponse(updatedMember);
    }

    private Long makeDeaconRequestSafe(MakeDeaconRequest request) {
        return request != null ? request.getMemberId() : null;
    }

    private static @NonNull BaptismRecord getBaptismRecord(UpdateMemberRequest memberRequest, BaptismRecord existing) {
        BaptismRecord baptismRecord = existing != null ? existing : new BaptismRecord();
        baptismRecord.setWorshipCenter(memberRequest.getWorshipCenter());
        baptismRecord.setDateOfBaptism(memberRequest.getDateOfBaptism());
        baptismRecord.setSerialNumber(memberRequest.getSerialNumber());
        baptismRecord.setBibleVerse(memberRequest.getBibleVerse());
        baptismRecord.setBaptizedBy(memberRequest.getBaptisedBy());
        baptismRecord.setRemark(memberRequest.getRemark());
        return baptismRecord;
    }
}
