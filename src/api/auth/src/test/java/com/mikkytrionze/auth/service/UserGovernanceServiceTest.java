package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.application.service.AuditLogService;
import com.mikkytrionze.auth.common.application.service.StepUpGuardService;
import com.mikkytrionze.auth.common.application.service.SuperAdminGovernanceService;
import com.mikkytrionze.auth.roles.domain.model.Permission;
import com.mikkytrionze.auth.roles.domain.model.Role;
import com.mikkytrionze.auth.roles.domain.repository.RoleRepository;
import com.mikkytrionze.auth.roles.domain.service.PermissionService;
import com.mikkytrionze.auth.user.application.service.SessionCutoffService;
import com.mikkytrionze.auth.user.application.service.UserGovernanceService;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.role.application.dto.ERole;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserGovernanceServiceTest {
    @Mock UserRepository userRepository;
    @Mock RoleRepository roleRepository;
    @Mock PermissionService permissionService;
    @Mock SessionCutoffService sessionCutoffService;
    @Mock AuditLogService auditLogService;
    @Mock StepUpGuardService stepUpGuardService;
    @Mock SuperAdminGovernanceService governanceService;
    @Mock PasswordEncoder passwordEncoder;
    @Mock com.mikkytrionze.auth.user.application.service.CredentialLifecycleService credentialLifecycleService;
    @Mock com.mikkytrionze.auth.common.application.service.RateLimitService rateLimitService;
    @Mock com.mikkytrionze.auth.common.infrastructure.config.RateLimitConfig rateLimitConfig;
    @Mock com.mikkytrionze.auth.user.application.service.PhoneNumberNormalizer phoneNumberNormalizer;
    UserGovernanceService service;

    @BeforeEach void setUp() {
        service = new UserGovernanceService(userRepository, roleRepository, permissionService, sessionCutoffService, auditLogService, stepUpGuardService, governanceService, new SimpleMeterRegistry(), passwordEncoder, credentialLifecycleService, rateLimitService, rateLimitConfig, phoneNumberNormalizer);
        org.mockito.Mockito.lenient().when(phoneNumberNormalizer.normalize(org.mockito.ArgumentMatchers.anyString())).thenReturn("");
    }

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    private User actor() { return User.builder().id(1L).username("actor").accountStatus(AccountStatus.ACTIVE).roles(new HashSet<>()).build(); }
    private User target(boolean root, AccountStatus status, Set<Role> roles) {
        return User.builder().id(2L).username("target").rootSuperAdmin(root).accountStatus(status).roles(new HashSet<>(roles)).build();
    }

    @Test
    void assignRole_superAdminRequiresStepUpAndCutsOff() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("actor","n"));
        User actor = actor(); User target = target(false, AccountStatus.ACTIVE, Set.of());
        when(governanceService.isSuperAdmin(actor)).thenReturn(true);
        Role superRole = Role.builder().id(10L).name(ERole.SUPER_ADMIN).build();
        when(userRepository.findByUsername("actor")).thenReturn(Optional.of(actor));
        when(userRepository.findById(2L)).thenReturn(Optional.of(target));
        when(roleRepository.findByName(ERole.SUPER_ADMIN)).thenReturn(Optional.of(superRole));

        service.assignRole(2L, ERole.SUPER_ADMIN, "tok");

        verify(governanceService).assertStepUpRequiredForSecondarySuperAdmin(actor, target, "tok", stepUpGuardService);
        verify(sessionCutoffService).cutoffUser(eq(target), eq("ROLE_ASSIGNED"), eq(1L), eq("actor"));
        verify(auditLogService).record(eq("USER_ROLE_ASSIGNED"), eq("USER"), eq("2"), eq("SUCCESS"), eq("SUPER_ADMIN"), eq(1L), eq("actor"), any(), any(), any(), any());
        assertTrue(target.getRoles().stream().anyMatch(r -> r.getName()==ERole.SUPER_ADMIN));
    }

    @Test
    void revokeRole_blocksRootSuperAdminMutation() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("actor","n"));
        User actor = actor(); User target = target(true, AccountStatus.ACTIVE, Set.of(Role.builder().name(ERole.SUPER_ADMIN).build()));
        when(governanceService.isSuperAdmin(actor)).thenReturn(true);
        when(userRepository.findByUsername("actor")).thenReturn(Optional.of(actor));
        when(userRepository.findById(2L)).thenReturn(Optional.of(target));
        doThrow(new ApiException(org.springframework.http.HttpStatus.FORBIDDEN, "ROOT_SUPER_ADMIN_IMMUTABLE", "x"))
                .when(governanceService).assertNotRootSuperAdminMutation(target, "demoted");

        ApiException ex = assertThrows(ApiException.class, () -> service.revokeRole(2L, ERole.SUPER_ADMIN, "tok"));
        assertEquals("ROOT_SUPER_ADMIN_IMMUTABLE", ex.getCode());
        verify(sessionCutoffService, never()).cutoffUser(any(), any(), any(), any());
    }

    @Test
    void setAccountStatus_blocksLastSuperAdminProtection() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("actor","n"));
        User actor = actor(); User target = target(false, AccountStatus.ACTIVE, Set.of(Role.builder().name(ERole.SUPER_ADMIN).build()));
        when(governanceService.isSuperAdmin(actor)).thenReturn(true);
        when(userRepository.findByUsername("actor")).thenReturn(Optional.of(actor));
        when(userRepository.findById(2L)).thenReturn(Optional.of(target));
        doThrow(new ApiException(org.springframework.http.HttpStatus.FORBIDDEN, "LAST_SUPER_ADMIN_PROTECTED", "x"))
                .when(governanceService).assertLastSuperAdminProtected(target, false, AccountStatus.DISABLED);

        ApiException ex = assertThrows(ApiException.class, () -> service.setAccountStatus(2L, AccountStatus.DISABLED, "tok"));
        assertEquals("LAST_SUPER_ADMIN_PROTECTED", ex.getCode());
    }

    @Test
    void setAccountStatus_deniesSelfStatusChangeAndAudits() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("actor","n"));
        User actor = actor();
        User self = User.builder().id(1L).username("actor")
                .accountStatus(AccountStatus.ACTIVE).roles(new HashSet<>()).build();
        when(userRepository.findByUsername("actor")).thenReturn(Optional.of(actor));
        when(userRepository.findById(1L)).thenReturn(Optional.of(self));

        ApiException ex = assertThrows(ApiException.class, () -> service.setAccountStatus(1L, AccountStatus.DISABLED, null));
        assertEquals("SELF_STATUS_CHANGE_FORBIDDEN", ex.getCode());
        verify(auditLogService).record(eq("USER_STATUS_CHANGE"), eq("USER"), eq("1"), eq("DENIED"),
                eq("SELF_STATUS_CHANGE_FORBIDDEN"), eq(1L), eq("actor"), any(), any(), any(), any());
        verify(userRepository, never()).save(any());
        verify(sessionCutoffService, never()).cutoffUser(any(), any(), any(), any());
    }

    @Test
    void setDirectPermissions_deniesWhenPolicyDisabledAndAudits() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("actor","n"));
        User actor = actor(); User target = target(false, AccountStatus.ACTIVE, Set.of());
        when(governanceService.isSuperAdmin(actor)).thenReturn(true);
        when(userRepository.findByUsername("actor")).thenReturn(Optional.of(actor));
        when(userRepository.findById(2L)).thenReturn(Optional.of(target));

        ApiException ex = assertThrows(ApiException.class, () -> service.setDirectPermissions(2L, Set.of("USERS:VIEW"), false, null));
        assertEquals(403, ex.getStatus().value());
        assertEquals("DIRECT_PERMISSIONS_DISABLED", ex.getCode());
        verify(auditLogService).record(eq("USER_DIRECT_PERMISSIONS"), eq("USER"), eq("2"), eq("DENIED"), eq("POLICY_DISABLED"), eq(1L), eq("actor"), any(), any(), any(), any());
        verify(sessionCutoffService, never()).cutoffUser(any(), any(), any(), any());
    }

    @Test
    void setDirectPermissions_allowsWhenPolicyEnabledAndCutsOff() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("actor","n"));
        User actor = actor(); User target = target(false, AccountStatus.ACTIVE, Set.of());
        when(governanceService.isSuperAdmin(actor)).thenReturn(true);
        Permission p = Permission.builder().id(5L).key("USERS:VIEW").name("CAN_VIEW_USERS").build();
        when(userRepository.findByUsername("actor")).thenReturn(Optional.of(actor));
        when(userRepository.findById(2L)).thenReturn(Optional.of(target));
        when(permissionService.findByName("USERS:VIEW")).thenReturn(Optional.of(p));

        service.setDirectPermissions(2L, Set.of("USERS:VIEW"), true, "tok");

        verify(governanceService).assertStepUpRequiredForSecondarySuperAdmin(actor, target, "tok", stepUpGuardService);
        verify(sessionCutoffService).cutoffUser(eq(target), eq("DIRECT_PERMISSIONS_CHANGED"), eq(1L), eq("actor"));
        verify(auditLogService).record(eq("USER_DIRECT_PERMISSIONS"), eq("USER"), eq("2"), eq("SUCCESS"), any(), eq(1L), eq("actor"), any(), any(), any(), any());
        assertTrue(target.getPermissions().stream().anyMatch(x -> "USERS:VIEW".equals(x.getKey())));
    }

    // ---------------------------------------------------------------
    // US2/T050: generated one-time credentials, reset and non-disclosure
    // ---------------------------------------------------------------

    private com.mikkytrionze.auth.user.application.service.TemporaryCredentialService.TemporaryCredential credential() {
        java.time.Instant issuedAt = java.time.Instant.now();
        return new com.mikkytrionze.auth.user.application.service.TemporaryCredentialService.TemporaryCredential(
                "Gen!eratedPassw0rd", "bcrypt-hash", issuedAt, issuedAt.plusSeconds(30L * 24 * 3600));
    }

    private void authenticateActor() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("actor", "n"));
        lenient().when(userRepository.findByUsername("actor")).thenReturn(Optional.of(actor()));
    }

    private void authenticateSuperAdminActor() {
        authenticateActor();
        lenient().when(governanceService.isSuperAdmin(any(User.class))).thenReturn(true);
    }

    @Test
    void provisionUser_ignoresCallerPasswordAndReturnsOneTimeCredentialOnce() {
        authenticateSuperAdminActor();
        Role memberRole = Role.builder().id(20L).name(ERole.MEMBER_UNBAPTISED).build();
        when(roleRepository.findByName(ERole.MEMBER_UNBAPTISED)).thenReturn(Optional.of(memberRole));
        when(userRepository.existsByUsername("new-admin")).thenReturn(false);
        com.mikkytrionze.auth.user.application.service.TemporaryCredentialService.TemporaryCredential credential = credential();
        org.mockito.ArgumentCaptor<User> createdCaptor = org.mockito.ArgumentCaptor.forClass(User.class);
        when(credentialLifecycleService.issue(createdCaptor.capture(), eq(1L), eq("actor"), eq("PROVISION")))
                .thenAnswer(invocation -> {
                    createdCaptor.getValue().setId(42L);
                    return credential;
                });

        UserGovernanceService.ManagedUserResponse response = service.provisionUser(
                "New-Admin", "CallerSupplied!1", Set.of(ERole.MEMBER_UNBAPTISED), AccountStatus.ACTIVE);

        assertEquals("new-admin", response.username());
        assertEquals("42", response.id());
        assertEquals(credential.plaintext(), response.oneTimePassword());
        assertEquals("ISSUED", response.credentialStatus());
        assertEquals(credential.expiresAt(), response.credentialExpiresAt());
        assertNull(createdCaptor.getValue().getPassword(),
                "caller-supplied password must never be stored");
        verify(passwordEncoder, never()).encode(anyString());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void listAndGetNeverExposeTheOneTimeCredential() {
        authenticateSuperAdminActor();
        User stored = User.builder().id(2L).username("stored-user").accountStatus(AccountStatus.ACTIVE)
                .roles(new HashSet<>()).permissions(new HashSet<>()).build();
        when(userRepository.findAll()).thenReturn(java.util.List.of(stored));
        when(userRepository.findById(2L)).thenReturn(Optional.of(stored));

        UserGovernanceService.ManagedUserResponse listed = service.listUsers().get(0);
        UserGovernanceService.ManagedUserResponse fetched = service.getUser(2L);

        assertNull(listed.oneTimePassword());
        assertNull(listed.credentialStatus());
        assertNull(listed.credentialExpiresAt());
        assertNull(fetched.oneTimePassword());
        assertNull(fetched.credentialStatus());
        verify(credentialLifecycleService, never()).issue(any(), any(), any(), any());
    }

    @Test
    void resetCredential_requiresStepUpAndReturnsFreshOneTimeCredential() {
        authenticateSuperAdminActor();
        User target = target(false, AccountStatus.ACTIVE, Set.of());
        when(userRepository.findById(2L)).thenReturn(Optional.of(target));
        com.mikkytrionze.auth.user.application.service.TemporaryCredentialService.TemporaryCredential credential = credential();
        when(credentialLifecycleService.reset(eq(target), eq(1L), eq("actor"), eq("ADMIN_RESET")))
                .thenReturn(credential);

        UserGovernanceService.CredentialResetResponse response =
                service.resetCredential(2L, "step-up-token");

        assertEquals(2L, response.userId());
        assertEquals("target", response.username());
        assertEquals(credential.plaintext(), response.temporaryPassword());
        assertEquals(credential.expiresAt(), response.expiresAt());
        assertEquals("ISSUED", response.credentialStatus());
        verify(governanceService).assertNotRootSuperAdminMutation(target, "credential-reset");
        verify(governanceService).assertStepUpRequiredForPrivilegedTarget(
                any(User.class), eq(target), eq("step-up-token"), eq(stepUpGuardService));
        verify(rateLimitService).check(eq("credential-reset:actor:2"), anyInt(), anyInt());
        verify(sessionCutoffService, never()).cutoffUser(any(), any(), any(), any());
    }

    @Test
    void resetCredential_deniesRootSuperAdminTargetEvenForSuperAdmin() {
        authenticateSuperAdminActor();
        User root = target(true, AccountStatus.ACTIVE, Set.of(Role.builder().name(ERole.SUPER_ADMIN).build()));
        when(userRepository.findById(2L)).thenReturn(Optional.of(root));
        doThrow(new ApiException(org.springframework.http.HttpStatus.FORBIDDEN,
                "ROOT_SUPER_ADMIN_IMMUTABLE", "Root Super Admin cannot be credential-reset"))
                .when(governanceService).assertNotRootSuperAdminMutation(root, "credential-reset");

        ApiException ex = assertThrows(ApiException.class,
                () -> service.resetCredential(2L, "step-up-token"));

        assertEquals("ROOT_SUPER_ADMIN_IMMUTABLE", ex.getCode());
        verify(credentialLifecycleService, never()).reset(any(), any(), any(), any());
    }

    @Test
    void resetCredential_deniesNonSuperAdminResettingAnotherAccount() {
        authenticateActor();
        User target = target(false, AccountStatus.ACTIVE, Set.of());
        when(userRepository.findById(2L)).thenReturn(Optional.of(target));

        ApiException ex = assertThrows(ApiException.class,
                () -> service.resetCredential(2L, "step-up-token"));

        assertEquals(403, ex.getStatus().value());
        assertEquals("AUTH_FORBIDDEN", ex.getCode());
        verify(credentialLifecycleService, never()).reset(any(), any(), any(), any());
    }

    @Test
    void resetCredential_allowsNonSuperAdminToResetSelf() {
        authenticateActor();
        User self = User.builder().id(1L).username("actor").accountStatus(AccountStatus.ACTIVE)
                .roles(new HashSet<>()).build();
        when(userRepository.findById(1L)).thenReturn(Optional.of(self));
        com.mikkytrionze.auth.user.application.service.TemporaryCredentialService.TemporaryCredential credential = credential();
        when(credentialLifecycleService.reset(eq(self), eq(1L), eq("actor"), eq("ADMIN_RESET")))
                .thenReturn(credential);

        UserGovernanceService.CredentialResetResponse response = service.resetCredential(1L, null);

        assertEquals(1L, response.userId());
        assertEquals("ISSUED", response.credentialStatus());
    }

    @Test
    void provisionUser_deniesNonSuperAdminActor() {
        authenticateActor();

        ApiException ex = assertThrows(ApiException.class,
                () -> service.provisionUser("new-user", null, Set.of(ERole.MEMBER_UNBAPTISED), AccountStatus.ACTIVE));

        assertEquals(403, ex.getStatus().value());
        assertEquals("AUTH_FORBIDDEN", ex.getCode());
        verify(credentialLifecycleService, never()).issue(any(), any(), any(), any());
    }

    @Test
    void listUsers_nonSuperAdminOnlySeesSelf() {
        authenticateActor();

        List<UserGovernanceService.ManagedUserResponse> users = service.listUsers();

        assertEquals(1, users.size());
        assertEquals("1", users.get(0).id());
        verify(userRepository, never()).findAll();
    }

    @Test
    void getUser_deniesNonSuperAdminReadingAnotherAccount() {
        authenticateActor();
        when(userRepository.findById(2L)).thenReturn(Optional.of(target(false, AccountStatus.ACTIVE, Set.of())));

        ApiException ex = assertThrows(ApiException.class, () -> service.getUser(2L));

        assertEquals(403, ex.getStatus().value());
        assertEquals("AUTH_FORBIDDEN", ex.getCode());
    }

    @Test
    void setAccountStatus_churchAdminCannotSuspendAnotherAccount() {
        authenticateActor();
        User target = target(false, AccountStatus.ACTIVE, Set.of());
        when(userRepository.findById(2L)).thenReturn(Optional.of(target));

        ApiException ex = assertThrows(ApiException.class,
                () -> service.setAccountStatus(2L, AccountStatus.SUSPENDED, "tok"));

        assertEquals(403, ex.getStatus().value());
        assertEquals("AUTH_FORBIDDEN", ex.getCode());
        verify(auditLogService).record(eq("USER_GOVERNANCE"), eq("USER"), eq("2"), eq("DENIED"),
                eq("GOVERNANCE_TARGET_FORBIDDEN"), eq(1L), eq("actor"), any(), any(), any(), any());
        verify(auditLogService, never()).record(eq("USER_STATUS_CHANGED"), any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
        verify(userRepository, never()).save(any());
        verify(sessionCutoffService, never()).cutoffUser(any(), any(), any(), any());
    }

    @Test
    void setAccountStatus_churchAdminCannotReactivateAnotherAccount() {
        authenticateActor();
        User target = target(false, AccountStatus.DISABLED, Set.of());
        when(userRepository.findById(2L)).thenReturn(Optional.of(target));

        ApiException ex = assertThrows(ApiException.class,
                () -> service.setAccountStatus(2L, AccountStatus.ACTIVE, "tok"));

        assertEquals(403, ex.getStatus().value());
        assertEquals("AUTH_FORBIDDEN", ex.getCode());
        verify(userRepository, never()).save(any());
        verify(sessionCutoffService, never()).cutoffUser(any(), any(), any(), any());
    }

    @Test
    void assignRole_churchAdminCannotMutateAnotherAccount() {
        authenticateActor();
        User target = target(false, AccountStatus.ACTIVE, Set.of());
        when(userRepository.findById(2L)).thenReturn(Optional.of(target));

        ApiException ex = assertThrows(ApiException.class,
                () -> service.assignRole(2L, ERole.PASTOR, null));

        assertEquals(403, ex.getStatus().value());
        assertEquals("AUTH_FORBIDDEN", ex.getCode());
        verify(roleRepository, never()).findByName(any());
        verify(userRepository, never()).save(any());
    }

    @Test
    void resetCredential_rateLimitedReturns429WithoutIssuingACredential() {
        authenticateActor();
        when(rateLimitConfig.getCredentialResetMaxRequests()).thenReturn(5);
        when(rateLimitConfig.getCredentialResetWindowMinutes()).thenReturn(15);
        doThrow(new ApiException(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                "Too many requests", java.util.Map.of("retryAfterSeconds", 900)))
                .when(rateLimitService).check(anyString(), anyInt(), anyInt());

        ApiException ex = assertThrows(ApiException.class,
                () -> service.resetCredential(2L, "step-up-token"));

        assertEquals(429, ex.getStatus().value());
        assertEquals("RATE_LIMITED", ex.getCode());
        assertEquals(900, ex.getDetails().get("retryAfterSeconds"));
        verify(credentialLifecycleService, never()).reset(any(), any(), any(), any());
        verify(userRepository, never()).findById(anyLong());
    }

    @Test
    void provisionUser_superAdminRoleStillRequiresAnActiveRootActor() {
        authenticateActor();
        when(governanceService.isSuperAdmin(any(User.class))).thenReturn(false);

        ApiException ex = assertThrows(ApiException.class, () -> service.provisionUser(
                "new-root", null, Set.of(ERole.SUPER_ADMIN), AccountStatus.ACTIVE));

        assertEquals(403, ex.getStatus().value());
        assertEquals("AUTH_FORBIDDEN", ex.getCode());
        verify(credentialLifecycleService, never()).issue(any(), any(), any(), any());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void activeRootInvariantRejectsRemovingTheLastActiveRoot() {
        User root = target(true, AccountStatus.ACTIVE, Set.of());
        when(userRepository.findAll()).thenReturn(java.util.List.of(root));

        ApiException ex = assertThrows(ApiException.class,
                () -> service.assertActiveRootInvariant(root, true));

        assertEquals(403, ex.getStatus().value());
        assertEquals("LAST_ROOT_SUPER_ADMIN_PROTECTED", ex.getCode());
    }

    @Test
    void activeRootInvariantAllowsRemovalWhenAnotherActiveRootRemains() {
        User root = target(true, AccountStatus.ACTIVE, Set.of());
        User otherRoot = User.builder().id(3L).username("other-root").rootSuperAdmin(true)
                .accountStatus(AccountStatus.ACTIVE).build();
        when(userRepository.findAll()).thenReturn(java.util.List.of(root, otherRoot));

        assertDoesNotThrow(() -> service.assertActiveRootInvariant(root, true));
    }
}
