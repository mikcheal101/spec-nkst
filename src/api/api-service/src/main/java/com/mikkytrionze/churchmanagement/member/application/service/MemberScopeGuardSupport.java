package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;

import java.util.ArrayList;
import java.util.List;

/** Church-scope visibility, self-row exclusion, and non-disclosing denial helpers. */
public class MemberScopeGuardSupport {

    private final SecurityUtils securityUtils;
    private final SecurityDenialAuditService denialAuditService;
    private final UserChurchScopeRepository userChurchScopeRepository;
    private final SubChurchAdminAssignmentRepository assignmentRepository;

    public MemberScopeGuardSupport(SecurityUtils securityUtils,
            SecurityDenialAuditService denialAuditService,
            UserChurchScopeRepository userChurchScopeRepository,
            SubChurchAdminAssignmentRepository assignmentRepository) {
        this.securityUtils = securityUtils;
        this.denialAuditService = denialAuditService;
        this.userChurchScopeRepository = userChurchScopeRepository;
        this.assignmentRepository = assignmentRepository;
    }

    boolean isChurchVisible(Long churchId) {
        if (churchId == null) {
            return false;
        }
        if (securityUtils.isSuperAdmin()) {
            return true;
        }
        return securityUtils.getScopedChurchIds().contains(churchId);
    }

    /** Self row is excluded only for a non-super-admin management viewer with a member row. */
    Long managementSelfMemberId() {
        if (securityUtils.isSuperAdmin() || !securityUtils.isManagementViewer()) {
            return null;
        }
        Member actor = securityUtils.getCurrentMemberOrNull();
        return actor == null ? null : actor.getId();
    }

    /** Read path: super-admin bypass plus the read-only viewer's own-church fallback. */
    void assertMemberReadable(Member member, String action) {
        if (member.getChurch() == null || !isChurchVisible(member.getChurch().getId())) {
            denyOutsideScope(member.getId(), action);
        }
    }

    /** Write path: requires an explicit/administered scope, never the read-only fallback. */
    void assertMemberWritable(Member member, String action) {
        if (member.getChurch() == null
                || !securityUtils.hasChurchScope(member.getChurch().getId(), true)) {
            denyOutsideScope(member.getId(), action);
        }
    }

    /** Active assignment affiliation first, then explicit scopes, deterministically ordered. */
    List<Long> affiliationChurchIds(Long userId) {
        List<Long> ids = new ArrayList<>();
        assignmentRepository.findByAssigneeUserIdAndStatus(userId,
                SubChurchAdminAssignment.Status.ACTIVE)
                .stream()
                .filter(assignment -> assignment.getChurch() != null
                        && assignment.getChurch().getId() != null)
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

    /** Out-of-scope read: audited denial surfacing as a non-disclosing 404. */
    public void denyOutsideScope(Long memberId, String action) {
        denialAuditService.recordDenied(action, "MEMBER",
                memberId == null ? null : String.valueOf(memberId), "MEMBER_OUTSIDE_SCOPE");
        throw new ResourceNotFoundException("Member", memberId);
    }
}
