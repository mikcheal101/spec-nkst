package com.mikkytrionze.churchmanagement.shared.security;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.exception.SelfRoleChangeNotAllowedException;
import com.mikkytrionze.churchmanagement.shared.exception.SelfTargetNotAllowedException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;

/**
 * Authoritative server-side self-target/self-role guard. The guard runs before any mutation,
 * event, outbox row, or success audit. It fails closed for a non-super-admin whose actor
 * identity cannot be resolved, and records exactly one denied audit row before throwing.
 *
 * <p>Super admins are exempt because they have no member row of their own to target; the
 * exemption never widens their scope and never creates a self-target path.</p>
 */
@Component
@RequiredArgsConstructor
public class SelfTargetGuard {

    private static final Set<String> SELF_ROLE_SCOPED_ROLES = Set.of("DEACON", "ELDER");

    public static final String ACTION_SELF_TARGET = "SELF_TARGET_DENIED";
    public static final String ACTION_SELF_ROLE = "SELF_ROLE_CHANGE_DENIED";

    private final SecurityUtils securityUtils;
    private final SecurityDenialAuditService denialAuditService;

    public void assertNotSelfMember(Long memberId) {
        if (securityUtils.isSuperAdmin()) {
            return;
        }
        Member actor = securityUtils.getCurrentMemberOrNull();
        if (actor == null || actor.getId() == null) {
            denyMember(memberId, "an unresolved actor");
        }
        if (memberId != null && memberId.equals(actor.getId())) {
            denyMember(memberId, "this operation");
        }
    }

    public void assertNotSelfMemberUser(Long targetUserId) {
        if (securityUtils.isSuperAdmin()) {
            return;
        }
        Long actorUserId = securityUtils.getCurrentUserIdOrNull();
        if (actorUserId == null) {
            denyMemberUser(targetUserId);
        }
        if (targetUserId != null && targetUserId.equals(actorUserId)) {
            denyMemberUser(targetUserId);
        }
    }

    /**
     * Denies a self-directed {@code DEACON}/{@code ELDER} creation. Auth governance applies the
     * same rule to every role and direct-permission mutation; this api-service guard covers the
     * role-creation paths it owns.
     *
     * <p>A null target user id means the target member has no linked login yet. That is not a
     * self-target: accountless members are eligible for these roles. The guard therefore resolves
     * the actor's member row as well and only fails closed when the actor itself cannot be
     * resolved.</p>
     */
    public void assertNotSelfRoleChange(Long targetUserId, Long targetMemberId, String roleName) {
        if (roleName == null
                || !SELF_ROLE_SCOPED_ROLES.contains(roleName.trim().toUpperCase(Locale.ROOT))) {
            return;
        }
        if (securityUtils.isSuperAdmin()) {
            return;
        }
        Long actorUserId = securityUtils.getCurrentUserIdOrNull();
        Member actor = securityUtils.getCurrentMemberOrNull();
        Long actorMemberId = actor == null ? null : actor.getId();
        if (actorUserId == null && actorMemberId == null) {
            denyRole(targetUserId != null ? targetUserId : targetMemberId, "an unresolved actor");
        }
        if (targetUserId != null && targetUserId.equals(actorUserId)) {
            denyRole(targetUserId, roleName);
        }
        if (targetMemberId != null && targetMemberId.equals(actorMemberId)) {
            denyRole(targetMemberId, roleName);
        }
    }

    /** Resolves self by the linked user id only; use the member-id overload for accountless members. */
    public void assertNotSelfRoleChange(Long targetUserId, String roleName) {
        assertNotSelfRoleChange(targetUserId, null, roleName);
    }

    private void denyMember(Long memberId, String operation) {
        denialAuditService.recordDenied(ACTION_SELF_TARGET, "MEMBER",
                memberId == null ? null : String.valueOf(memberId), SelfTargetNotAllowedException.CODE);
        throw new SelfTargetNotAllowedException(operation);
    }

    private void denyMemberUser(Long targetUserId) {
        denialAuditService.recordDenied(ACTION_SELF_TARGET, "USER",
                targetUserId == null ? null : String.valueOf(targetUserId),
                SelfTargetNotAllowedException.CODE);
        throw new SelfTargetNotAllowedException("this operation");
    }

    private void denyRole(Long targetUserId, String operation) {
        denialAuditService.recordDenied(ACTION_SELF_ROLE, "USER",
                targetUserId == null ? null : String.valueOf(targetUserId),
                SelfRoleChangeNotAllowedException.CODE);
        throw new SelfRoleChangeNotAllowedException(operation);
    }
}
