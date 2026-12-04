package com.mikkytrionze.churchmanagement.elder.application.service;

import com.mikkytrionze.elder.application.dto.ElderCreatedEvent;
import com.mikkytrionze.churchmanagement.elder.api.request.MakeElderRequest;
import com.mikkytrionze.churchmanagement.elder.domain.gateway.ElderEventPublisher;
import com.mikkytrionze.churchmanagement.elder.domain.model.Elder;
import com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository;
import com.mikkytrionze.churchmanagement.elder.domain.service.ElderService;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.api.response.RoleHolderPage;
import com.mikkytrionze.churchmanagement.member.api.response.RoleHolderResponse;
import com.mikkytrionze.churchmanagement.member.application.mapper.MemberMapper;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.audit.RoleAssignmentProvenanceService;
import com.mikkytrionze.churchmanagement.shared.exception.DuplicateResourceException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
public class ElderServiceImpl implements ElderService {

    private final MemberRepository memberRepository;
    private final SecurityUtils securityUtils;
    private final ElderRepository elderRepository;
    private final ElderEventPublisher elderEventPublisher;
    private final SelfTargetGuard selfTargetGuard;
    private final RoleAssignmentProvenanceService provenanceService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService searchOutboxService;


    @Override
    public RoleHolderPage getElders(Pageable pageable) {
        log.info("Fetching elders for the caller's resolved scope");

        Page<Member> elders;
        if (securityUtils.isSuperAdmin()) {
            elders = elderRepository.findAll(pageable).map(Elder::getMember);
        } else {
            Set<Long> scopedChurchIds = securityUtils.getScopedChurchIds();
            if (scopedChurchIds.isEmpty()) {
                return toRoleHolderPage(new PageImpl<>(List.of(), pageable, 0));
            }
            elders = elderRepository.findAllByChurchIdIn(scopedChurchIds, pageable);
        }

        return toRoleHolderPage(elders);
    }

    @Override
    public MemberResponse getElder(Long elderId) {
        log.info("Fetching elder: {}", elderId);

        Member elder;
        if (securityUtils.isSuperAdmin()) {
            elder = elderRepository.findByMemberId(elderId)
                    .map(Elder::getMember)
                    .orElseThrow(() -> new ResourceNotFoundException("Elder not found!"));
        } else {
            Set<Long> scopedChurchIds = securityUtils.getScopedChurchIds();
            if (scopedChurchIds.isEmpty()) {
                throw new ResourceNotFoundException("Elder not found!");
            }
            elder = elderRepository.findByChurchIdIn(scopedChurchIds, elderId)
                    .orElseThrow(() -> new ResourceNotFoundException("Elder not found!"));
        }

        return MemberMapper.toResponse(elder);
    }

    @Override
    @Transactional
    public Boolean makeElder(MakeElderRequest makeElderRequest) {
        log.info("Promoting member {} to elder", makeElderRequest.getMemberId());

        // 1. Check if the member exists
        Member member = memberRepository.findById(makeElderRequest.getMemberId())
                .orElseThrow(() -> new ResourceNotFoundException("Elder", makeElderRequest.getMemberId()));

        // 2. Self-role precedence: deny before duplicate check, save, outbox, or event.
        selfTargetGuard.assertNotSelfRoleChange(member.getUserId(), member.getId(), "ELDER");
        securityUtils.assertChurchScope(member.getChurch().getId());

        // 3. Confirm if the member is already an elder in any church. The role belongs to the
        // person, not the church row, so a member move must not allow a duplicate role.
        elderRepository.findByMemberId(member.getId())
                .ifPresent(e -> {
                    throw new DuplicateResourceException("Member is already an elder!");
                });

        // 4. Create and save the new Elder record
        Elder newElder = Elder.builder()
                .member(member)
                .church(member.getChurch())
                .build();

        Elder elder = elderRepository.save(newElder);
        enqueueMember(elder.getMember());
        provenanceService.recordAssigned(securityUtils.getCurrentUserIdOrNull(),
                currentActorName(), elder.getMember().getUserId());

        // 5. Emit Kafka only after commit: a rollback must never leave auth with an ELDER role
        // that has no backing row. Accountless members still emit an event; auth defers the grant.
        ElderCreatedEvent createdEvent = ElderCreatedEvent.builder()
                .elderId(elder.getId())
                .activate(Boolean.TRUE)
                .userId(elder.getMember().getUserId())
                .memberId(elder.getMember().getId())
                .build();
        publishAfterCommit(() -> elderEventPublisher.publishElderCreated(createdEvent));

        log.info("Member {} successfully promoted to elder", member.getId());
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

    @Override
    public Page<MemberResponse> searchEligibleMembersForElder(String query, Pageable pageable) throws ResourceNotFoundException {
        log.info("Searching eligible members for elder in the caller's resolved scope with query: '{}'", query);

        Page<Member> churchMembers;
        if (securityUtils.isSuperAdmin()) {
            churchMembers = elderRepository.searchEligibleMembersGlobal(
                    query == null ? "" : query.trim(), pageable);
        } else {
            Set<Long> scopedChurchIds = securityUtils.getScopedChurchIds();
            if (scopedChurchIds.isEmpty()) {
                return new PageImpl<>(List.of(), pageable, 0);
            }
            churchMembers = elderRepository.searchEligibleMembersInScope(scopedChurchIds, query, pageable);
        }

        return churchMembers.map(MemberMapper::toResponse);
    }
}
