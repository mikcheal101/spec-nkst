package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.application.service.AuditLogService;
import com.mikkytrionze.auth.common.application.service.RateLimitService;
import com.mikkytrionze.auth.common.application.service.StepUpGuardService;
import com.mikkytrionze.auth.common.application.service.SuperAdminGovernanceService;
import com.mikkytrionze.auth.common.infrastructure.config.AuthPolicyConstants;
import com.mikkytrionze.auth.common.infrastructure.config.RateLimitConfig;
import com.mikkytrionze.auth.common.infrastructure.redis.RedisKeyNamespaces;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService.TemporaryCredential;
import com.mikkytrionze.auth.roles.domain.model.Permission;
import com.mikkytrionze.auth.roles.domain.model.Role;
import com.mikkytrionze.auth.roles.domain.repository.RoleRepository;
import com.mikkytrionze.auth.roles.domain.service.PermissionService;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.role.application.dto.ERole;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserGovernanceService {
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PermissionService permissionService;
    private final SessionCutoffService sessionCutoffService;
    private final AuditLogService auditLogService;
    private final StepUpGuardService stepUpGuardService;
    private final SuperAdminGovernanceService governanceService;
    private final MeterRegistry meterRegistry;
    private final PasswordEncoder passwordEncoder;
    private final CredentialLifecycleService credentialLifecycleService;
    private final RateLimitService rateLimitService;
    private final RateLimitConfig rateLimitConfig;
    private final PhoneNumberNormalizer phoneNumberNormalizer;

    @Transactional(readOnly = true)
    public List<ManagedUserResponse> listUsers() {
        return Timer.builder("governance.user.list.timer").register(meterRegistry).record(() -> {
            User actor = actor();
            // A non-super-admin church administrator gets no governance rows: the list must not
            // expose self role/status actions, and the Admins page renders an explicit
            // governance-unavailable state. Other non-super-admin roles keep the existing
            // actor-only behavior.
            List<User> visible;
            if (governanceService.isSuperAdmin(actor)) {
                visible = userRepository.findAll();
            } else if (isChurchAdministrator(actor)) {
                visible = List.of();
            } else {
                visible = List.of(actor);
            }
            return visible.stream()
                    .sorted(Comparator.comparing(User::getId))
                    .map(this::toManagedUserResponse)
                    .toList();
        });
    }

    private boolean isChurchAdministrator(User user) {
        return user != null && user.getRoles() != null && user.getRoles().stream()
                .anyMatch(role -> role != null && role.getName() == ERole.CHURCH_ADMIN);
    }

    /**
     * Self-deactivation or self-suspension is a self-lockout path. It is rejected even though the
     * governance list hides the actor's own row: hiding is usability, not the control.
     */
    private void assertNotSelfStatusChange(User actor, User target) {
        if (!sameUser(actor, target)) {
            return;
        }
        auditLogService.record("USER_STATUS_CHANGE", "USER", String.valueOf(target.getId()), "DENIED",
                "SELF_STATUS_CHANGE_FORBIDDEN", actor.getId(), actor.getUsername(), null, null, null, null);
        throw new ApiException(HttpStatus.FORBIDDEN, "SELF_STATUS_CHANGE_FORBIDDEN",
                "You cannot change your own account status");
    }

    private void assertNotSelfRoleChange(User actor, User target, String operation) {
        if (!sameUser(actor, target)) {
            return;
        }
        auditLogService.record("USER_ROLE_CHANGE", "USER", String.valueOf(target.getId()), "DENIED",
                "SELF_ROLE_CHANGE_FORBIDDEN", actor.getId(), actor.getUsername(), null, null, null, null);
        throw new ApiException(HttpStatus.FORBIDDEN, "SELF_ROLE_CHANGE_FORBIDDEN",
                "You cannot change your own roles or permissions for " + operation);
    }

    /**
     * Target authorization for every governance mutation. Hidden rows and controller
     * {@code @PreAuthorize} expressions are not the control: a caller that reaches the service
     * with a church-scoped token must not be able to mutate another account, suspend a super
     * admin, or reactivate a security-disabled account. Only a super admin may govern a
     * different account; the self paths are handled (and denied) by the self-* guards above.
     */
    private void assertCanGovernTarget(User actor, User target, String action) {
        if (sameUser(actor, target)) return;
        if (governanceService.isSuperAdmin(actor)) return;
        auditLogService.record("USER_GOVERNANCE", "USER",
                target == null ? null : String.valueOf(target.getId()), "DENIED",
                "GOVERNANCE_TARGET_FORBIDDEN", actor == null ? null : actor.getId(),
                actor == null ? null : actor.getUsername(), null, null, null, null);
        throw new ApiException(HttpStatus.FORBIDDEN, "AUTH_FORBIDDEN",
                "Only Super Admin can manage another account");
    }

    @Transactional(readOnly = true)
    public ManagedUserResponse getUser(Long targetUserId) {
        return Timer.builder("governance.user.view.timer").register(meterRegistry).record(() -> {
            User actor = actor();
            User target = user(targetUserId);
            assertCanViewTarget(actor, target);
            return toManagedUserResponse(target);
        });
    }

    /**
     * Provisioning never accepts a caller-supplied password. The plaintext is generated
     * here, returned exactly once in this response, and never reproduced by list/get.
     */
    @Transactional
    public ManagedUserResponse provisionUser(String username, String ignoredRawPassword, Set<ERole> roles, AccountStatus status) {
        return Timer.builder("governance.user.provision.timer").register(meterRegistry).record(() -> {
            User actor = actor();
            // Provisioning creates a global identity; it is not scoped to a church and must not
            // be reachable by a church-scoped operator who only holds MEMBERS:CREATE.
            if (!governanceService.isSuperAdmin(actor)) {
                throw new ApiException(HttpStatus.FORBIDDEN, "AUTH_FORBIDDEN",
                        "Only Super Admin can provision users");
            }
            String canonical = canonicalUsername(username);
            if (canonical.isBlank()) throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "username is required");
            if (userRepository.existsByUsername(canonical)) throw new ApiException(HttpStatus.CONFLICT, "USERNAME_ALREADY_EXISTS", "Username already exists");
            AccountStatus effectiveStatus = status == null ? AccountStatus.ACTIVE : status;
            Set<Role> resolvedRoles = (roles == null || roles.isEmpty())
                    ? Set.of(roleRepository.findByName(ERole.MEMBER_UNBAPTISED).orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "ROLE_INVALID", "Default role not found")))
                    : roles.stream().map(r -> roleRepository.findByName(r).orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "ROLE_INVALID", "Role not found"))).collect(Collectors.toSet());
            if (resolvedRoles.stream().anyMatch(r -> r.getName() == ERole.SUPER_ADMIN) && !governanceService.isSuperAdmin(actor)) {
                throw new ApiException(HttpStatus.FORBIDDEN, "AUTH_FORBIDDEN", "Only Super Admin can provision Super Admin users");
            }
            User created = User.builder()
                    .username(canonical)
                    .accountStatus(effectiveStatus)
                    .rootSuperAdmin(false)
                    .permissionEpoch(0L)
                    .roles(new HashSet<>(resolvedRoles))
                    .permissions(new HashSet<>())
                    .build();
            TemporaryCredential credential = credentialLifecycleService.issue(created, actor.getId(),
                    actor.getUsername(), "PROVISION");
            auditLogService.record("USER_PROVISIONED", "USER", String.valueOf(created.getId()), "SUCCESS", created.getAccountStatus().name(), actor.getId(), actor.getUsername(), null, null, null, null);
            return toManagedUserResponse(created, credential.plaintext(), credential.expiresAt());
        });
    }

    /**
     * Authorized reset: the only recovery path for a lost/expired one-time credential.
     * Requires step-up for privileged targets and returns a fresh plaintext exactly once.
     */
    @Transactional
    public CredentialResetResponse resetCredential(Long targetUserId, String stepUpToken) {
        User actor = actor();
        rateLimitService.check(RedisKeyNamespaces.CREDENTIAL_RESET_PREFIX + actor.getUsername() + ":" + targetUserId,
                rateLimitConfig.getCredentialResetMaxRequests(), rateLimitConfig.getCredentialResetWindowMinutes());
        User target = user(targetUserId);
        // The root account is immutable on every other governance path; credential reset must
        // not become the exception that hands out a fresh root plaintext.
        governanceService.assertNotRootSuperAdminMutation(target, "credential-reset");
        assertCanResetTarget(actor, target);
        // Any super-admin target needs step-up, and that is independent of the actor's role:
        // a non-super-admin actor was already rejected by assertCanResetTarget for other users.
        governanceService.assertStepUpRequiredForPrivilegedTarget(actor, target, stepUpToken, stepUpGuardService);
        TemporaryCredential credential = credentialLifecycleService.reset(target, actor.getId(),
                actor.getUsername(), "ADMIN_RESET");
        return new CredentialResetResponse(target.getId(), target.getUsername(),
                credential.plaintext(), credential.expiresAt(), "ISSUED");
    }

    /**
     * Read scope: super admins see every account; everyone else sees only their own record.
     * The auth service has no church model, so "self-only" is the safe interim boundary until
     * a church claim is carried on the actor token.
     */
    private void assertCanViewTarget(User actor, User target) {
        if (governanceService.isSuperAdmin(actor)) return;
        if (sameUser(actor, target)) return;
        throw new ApiException(HttpStatus.FORBIDDEN, "AUTH_FORBIDDEN",
                "Only Super Admin can view another account");
    }

    /**
     * Write scope for credential reset: a super admin may reset any non-root account; a
     * non-super-admin operator may reset only its own steady-state credential. Reprovisioning
     * a temporary member credential (019 R-02/FR-009: rotation still pending) is admin-only:
     * a member must never mint a fresh temporary credential for itself, so self-service reset
     * of a rotation-gated account is denied with {@code AUTH_FORBIDDEN} and only a super-admin
     * reprovision may renew the 7-day window (version bump plus {@code CREDENTIAL_RESET} audit
     * happen in {@code CredentialLifecycleService.reset}).
     */
    private void assertCanResetTarget(User actor, User target) {
        if (governanceService.isSuperAdmin(actor)) return;
        if (sameUser(actor, target) && !isTemporaryReprovision(target)) return;
        throw new ApiException(HttpStatus.FORBIDDEN, "AUTH_FORBIDDEN",
                "Only Super Admin can reset another account's credential");
    }

    /**
     * A rotation-gated account still holds a single-reveal temporary credential (issued or
     * expired). Renewing it is a reprovision, not a steady-state reset, and is admin-only.
     */
    private boolean isTemporaryReprovision(User target) {
        return target != null && target.isMustChangePassword();
    }

    private boolean sameUser(User actor, User target) {
        return actor != null && target != null && actor.getId() != null
                && actor.getId().equals(target.getId());
    }

    /**
     * Reject any role/status change that would leave zero active root super-admins. This is a
     * defense-in-depth invariant in addition to root immutability and last-super-admin guards.
     */
    public void assertActiveRootInvariant(User target, boolean removesActiveRoot) {
        if (!removesActiveRoot || target == null || !target.isRootSuperAdmin()
                || target.getAccountStatus() != AccountStatus.ACTIVE) {
            return;
        }
        long remainingActiveRoots = userRepository.findAll().stream()
                .filter(User::isRootSuperAdmin)
                .filter(u -> u.getAccountStatus() == AccountStatus.ACTIVE)
                .filter(u -> !java.util.Objects.equals(u.getId(), target.getId()))
                .count();
        if (remainingActiveRoots < 1) {
            throw new ApiException(HttpStatus.FORBIDDEN, "LAST_ROOT_SUPER_ADMIN_PROTECTED",
                    "At least one active Root Super Admin must remain");
        }
    }

    private String canonicalUsername(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        try {
            String normalized = phoneNumberNormalizer.normalize(trimmed);
            if (!normalized.isBlank()) return normalized;
        } catch (IllegalArgumentException ignored) {
            // Non-phone username.
        }
        return trimmed.toLowerCase(java.util.Locale.ROOT);
    }

    @Transactional
    public void assignRole(Long targetUserId, ERole roleName, String stepUpToken) {
        Timer.builder("governance.user.assign_role.timer").register(meterRegistry).record(() -> {
            User actor = actor();
            User target = user(targetUserId);
            assertNotSelfRoleChange(actor, target, "assign role");
            assertCanGovernTarget(actor, target, "assign role");
            Role role = roleRepository.findByName(roleName).orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "ROLE_INVALID", "Role not found"));
            if (roleName == ERole.SUPER_ADMIN) {
                governanceService.assertStepUpRequiredForSecondarySuperAdmin(actor, target, stepUpToken, stepUpGuardService);
            }
            if (target.getRoles().stream().anyMatch(r -> r.getName() == roleName)) return;
            target.getRoles().add(role);
            userRepository.save(target);
            sessionCutoffService.cutoffUser(target, "ROLE_ASSIGNED", actor.getId(), actor.getUsername());
            auditLogService.record("USER_ROLE_ASSIGNED", "USER", String.valueOf(target.getId()), "SUCCESS", roleName.name(), actor.getId(), actor.getUsername(), null, null, null, null);
        });
    }

    @Transactional
    public void revokeRole(Long targetUserId, ERole roleName, String stepUpToken) {
        Timer.builder("governance.user.revoke_role.timer").register(meterRegistry).record(() -> {
            User actor = actor();
            User target = user(targetUserId);
            assertNotSelfRoleChange(actor, target, "revoke role");
            assertCanGovernTarget(actor, target, "revoke role");
            governanceService.assertNotRootSuperAdminMutation(target, "demoted");
            assertActiveRootInvariant(target, target.isRootSuperAdmin());
            if (roleName == ERole.SUPER_ADMIN) {
                governanceService.assertStepUpRequiredForSecondarySuperAdmin(actor, target, stepUpToken, stepUpGuardService);
                governanceService.assertLastSuperAdminProtected(target, true, null);
            }
            target.setRoles(target.getRoles().stream().filter(r -> r.getName() != roleName).collect(Collectors.toSet()));
            userRepository.save(target);
            sessionCutoffService.cutoffUser(target, "ROLE_REVOKED", actor.getId(), actor.getUsername());
            auditLogService.record("USER_ROLE_REVOKED", "USER", String.valueOf(target.getId()), "SUCCESS", roleName.name(), actor.getId(), actor.getUsername(), null, null, null, null);
        });
    }

    @Transactional
    public void setAccountStatus(Long targetUserId, AccountStatus status, String stepUpToken) {
        Timer.builder("governance.user.status.timer").register(meterRegistry).record(() -> {
            User actor = actor();
            User target = user(targetUserId);
            assertNotSelfStatusChange(actor, target);
            assertCanGovernTarget(actor, target, "change status");
            if (status != AccountStatus.ACTIVE) governanceService.assertNotRootSuperAdminMutation(target, "disabled/suspended");
            assertActiveRootInvariant(target, status != AccountStatus.ACTIVE);
            governanceService.assertStepUpRequiredForSecondarySuperAdmin(actor, target, stepUpToken, stepUpGuardService);
            governanceService.assertLastSuperAdminProtected(target, false, status);
            target.setAccountStatus(status);
            userRepository.save(target);
            sessionCutoffService.cutoffUser(target, "ACCOUNT_STATUS_CHANGED", actor.getId(), actor.getUsername());
            auditLogService.record("USER_STATUS_CHANGED", "USER", String.valueOf(target.getId()), "SUCCESS", status.name(), actor.getId(), actor.getUsername(), null, null, null, null);
        });
    }

    @Transactional
    public void setDirectPermissions(Long targetUserId, Set<String> keys, boolean policyEnabled, String stepUpToken) {
        Timer.builder("governance.user.direct_permissions.timer").register(meterRegistry).record(() -> {
            User actor = actor();
            User target = user(targetUserId);
            assertNotSelfRoleChange(actor, target, "set direct permissions");
            assertCanGovernTarget(actor, target, "set direct permissions");
            if (!policyEnabled) {
                auditLogService.record("USER_DIRECT_PERMISSIONS", "USER", String.valueOf(target.getId()), "DENIED", "POLICY_DISABLED", actor.getId(), actor.getUsername(), null, null, null, null);
                throw new ApiException(HttpStatus.FORBIDDEN, "DIRECT_PERMISSIONS_DISABLED", "Direct user permissions are disabled by policy");
            }
            governanceService.assertStepUpRequiredForSecondarySuperAdmin(actor, target, stepUpToken, stepUpGuardService);
            Set<Permission> perms = keys == null ? Set.of() : keys.stream().map(permissionService::findByName).filter(java.util.Optional::isPresent).map(java.util.Optional::get).collect(Collectors.toSet());
            target.setPermissions(new HashSet<>(perms));
            userRepository.save(target);
            sessionCutoffService.cutoffUser(target, "DIRECT_PERMISSIONS_CHANGED", actor.getId(), actor.getUsername());
            auditLogService.record("USER_DIRECT_PERMISSIONS", "USER", String.valueOf(target.getId()), "SUCCESS", null, actor.getId(), actor.getUsername(), null, null, null, null);
        });
    }

    private ManagedUserResponse toManagedUserResponse(User u) {
        return toManagedUserResponse(u, null, null);
    }

    private ManagedUserResponse toManagedUserResponse(User u, String oneTimePassword, java.time.Instant credentialExpiresAt) {
        Set<String> roles = u.getRoles() == null ? Set.of() : u.getRoles().stream().map(r -> r.getName().name()).collect(Collectors.toSet());
        Set<String> permissions = u.getPermissions() == null ? Set.of() : u.getPermissions().stream()
                .flatMap(p -> java.util.stream.Stream.of(p.getKey(), p.getName()))
                .filter(v -> v != null && !v.isBlank())
                .collect(Collectors.toSet());
        return new ManagedUserResponse(String.valueOf(u.getId()), u.getUsername(), roles,
                u.getAccountStatus() == null ? "ACTIVE" : u.getAccountStatus().name(), null, permissions,
                oneTimePassword, oneTimePassword == null ? null : "ISSUED", credentialExpiresAt);
    }

    private User actor() {
        String name = SecurityContextHolder.getContext().getAuthentication() != null ? SecurityContextHolder.getContext().getAuthentication().getName() : null;
        if (name == null) throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_UNAUTHORIZED", "Authentication required");
        return userRepository.findByUsername(name).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_UNAUTHORIZED", "Authentication required"));
    }

    private User user(Long id) { return userRepository.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found")); }

    public record ManagedUserResponse(String id, String username, Set<String> roles, String status,
                                      String churchId, Set<String> permissions, String oneTimePassword,
                                      String credentialStatus, java.time.Instant credentialExpiresAt) {
        /** The one-time plaintext must never reach a log line. */
        @Override
        public String toString() {
            return "ManagedUserResponse[id=" + id + ", username=" + username + ", roles=" + roles
                    + ", status=" + status + ", churchId=" + churchId + ", permissions=" + permissions
                    + ", credentialStatus=" + credentialStatus
                    + ", credentialExpiresAt=" + credentialExpiresAt + "]";
        }
    }

    public record CredentialResetResponse(Long userId, String username, String temporaryPassword,
                                          java.time.Instant expiresAt, String credentialStatus) {
        /** The one-time plaintext must never reach a log line. */
        @Override
        public String toString() {
            return "CredentialResetResponse[userId=" + userId + ", username=" + username
                    + ", expiresAt=" + expiresAt + ", credentialStatus=" + credentialStatus + "]";
        }
    }
}
