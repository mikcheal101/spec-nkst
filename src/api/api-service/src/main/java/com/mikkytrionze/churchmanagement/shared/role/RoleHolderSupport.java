package com.mikkytrionze.churchmanagement.shared.role;

import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.api.response.RoleHolderPage;
import com.mikkytrionze.churchmanagement.member.api.response.RoleHolderResponse;
import com.mikkytrionze.churchmanagement.member.application.mapper.MemberMapper;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.shared.audit.RoleAssignmentProvenanceService;
import java.util.List;
import java.util.Map;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Single definition of the role-holder mapping shared by the deacon and elder journeys
 * (HYG-DEAD-004). Both services delegate here so mapping, actor fallback, search-outbox
 * enqueue, and after-commit publishing stay line-identical by construction.
 */
public final class RoleHolderSupport {

    private RoleHolderSupport() {}

    public static RoleHolderPage toRoleHolderPage(Page<? extends Member> page,
                                                  RoleAssignmentProvenanceService provenanceService) {
        List<MemberResponse> rows = page.getContent().stream().map(MemberMapper::toResponse).toList();
        Map<String, String> provenance = provenanceService.provenanceFor(
                rows.stream().map(MemberResponse::getUserId).toList());
        List<RoleHolderResponse> content = rows.stream()
                .map(row -> RoleHolderResponse.from(row, provenance.getOrDefault(
                        String.valueOf(row.getUserId()), RoleAssignmentProvenanceService.UNVERIFIED)))
                .toList();
        return new RoleHolderPage(content, page.getPageable(), page.getTotalElements());
    }

    public static String currentActorName() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null ? "unknown" : authentication.getName();
    }

    public static void enqueueMember(Member member, SearchOutboxService searchOutboxService) {
        if (searchOutboxService != null && member != null) {
            searchOutboxService.enqueueUpsert(
                    SearchEntityType.MEMBER,
                    member.getId(), System.currentTimeMillis(), MDC.get("correlationId"));
        }
    }

    /** Runs the broker publish after the surrounding transaction commits, never before. */
    public static void publishAfterCommit(Runnable publish) {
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
}
