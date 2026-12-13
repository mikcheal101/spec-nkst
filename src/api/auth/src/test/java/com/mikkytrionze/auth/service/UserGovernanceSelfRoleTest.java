package com.mikkytrionze.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class UserGovernanceSelfRoleTest {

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
    private User actor;

    @BeforeEach
    void setUp() {
        service = new UserGovernanceService(userRepository, roleRepository, permissionService,
                sessionCutoffService, auditLogService, stepUpGuardService, governanceService,
                new SimpleMeterRegistry(), passwordEncoder, credentialLifecycleService,
                rateLimitService, rateLimitConfig, phoneNumberNormalizer);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("actor", "n"));
        actor = User.builder().id(1L).username("actor").accountStatus(AccountStatus.ACTIVE)
                .roles(new HashSet<>(Set.of(Role.builder().id(3L).name(ERole.PASTOR).build())))
                .permissions(new HashSet<>()).build();
        org.mockito.Mockito.lenient().when(userRepository.findByUsername("actor"))
                .thenReturn(java.util.Optional.of(actor));
        org.mockito.Mockito.lenient().when(userRepository.findById(1L))
                .thenReturn(java.util.Optional.of(actor));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @EnumSource(ERole.class)
    void selfAssignRoleIsDeniedForEveryRole(ERole role) {
        Set<Role> before = new HashSet<>(actor.getRoles());

        ApiException ex = assertThrows(ApiException.class,
                () -> service.assignRole(1L, role, null));

        assertEquals(403, ex.getStatus().value());
        assertEquals("SELF_ROLE_CHANGE_FORBIDDEN", ex.getCode());
        assertEquals(before, actor.getRoles());
        verify(roleRepository, never()).findByName(any());
        verify(userRepository, never()).save(any());
        verify(sessionCutoffService, never()).cutoffUser(any(), any(), any(), any());
        verify(auditLogService).record(eq("USER_ROLE_CHANGE"), eq("USER"), eq("1"),
                eq("DENIED"), eq("SELF_ROLE_CHANGE_FORBIDDEN"), eq(1L), eq("actor"),
                any(), any(), any(), any());
        verify(auditLogService, never()).record(eq("USER_ROLE_ASSIGNED"), any(), any(),
                eq("SUCCESS"), any(), any(), any(), any(), any(), any(), any());
    }

    @ParameterizedTest
    @EnumSource(ERole.class)
    void selfRevokeRoleIsDeniedForEveryRole(ERole role) {
        actor.setRoles(new HashSet<>(Set.of(Role.builder().id(3L).name(ERole.PASTOR).build(),
                Role.builder().id(4L).name(ERole.DEACON).build())));
        Set<Role> before = new HashSet<>(actor.getRoles());

        ApiException ex = assertThrows(ApiException.class,
                () -> service.revokeRole(1L, role, null));

        assertEquals(403, ex.getStatus().value());
        assertEquals("SELF_ROLE_CHANGE_FORBIDDEN", ex.getCode());
        assertEquals(before, actor.getRoles());
        verify(userRepository, never()).save(any());
        verify(sessionCutoffService, never()).cutoffUser(any(), any(), any(), any());
        verify(auditLogService, never()).record(eq("USER_ROLE_REVOKED"), any(), any(),
                eq("SUCCESS"), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void selfDirectPermissionsIsDeniedWithoutChangingPermissions() {
        actor.setPermissions(new HashSet<>(Set.of(
                Permission.builder().id(9L).key("USERS:VIEW").name("CAN_VIEW_USERS").build())));
        Set<Permission> before = new HashSet<>(actor.getPermissions());

        ApiException ex = assertThrows(ApiException.class,
                () -> service.setDirectPermissions(1L, Set.of("ROLES:MANAGE"), true, null));

        assertEquals(403, ex.getStatus().value());
        assertEquals("SELF_ROLE_CHANGE_FORBIDDEN", ex.getCode());
        assertEquals(before, actor.getPermissions());
        verify(permissionService, never()).findByName(any());
        verify(userRepository, never()).save(any());
        verify(sessionCutoffService, never()).cutoffUser(any(), any(), any(), any());
        verify(auditLogService, never()).record(eq("USER_DIRECT_PERMISSIONS"), any(), any(),
                eq("SUCCESS"), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void nonAdminSelfAssignChurchAdminDeniedWithNoRowWritten() {
        Set<Role> before = new HashSet<>(actor.getRoles());

        ApiException ex = assertThrows(ApiException.class,
                () -> service.assignRole(1L, ERole.CHURCH_ADMIN, null));

        assertEquals(403, ex.getStatus().value());
        assertEquals(before, actor.getRoles());
        verify(roleRepository, never()).findByName(any());
        verify(userRepository, never()).save(any());
        verify(sessionCutoffService, never()).cutoffUser(any(), any(), any(), any());
    }

    @Test
    void churchAdminAssignForeignUserDeniedWithNoRowWritten() {
        actor.setRoles(new HashSet<>(Set.of(Role.builder().id(8L).name(ERole.CHURCH_ADMIN).build())));
        User target = User.builder().id(2L).username("foreign").accountStatus(AccountStatus.ACTIVE)
                .roles(new HashSet<>()).build();
        when(userRepository.findById(2L)).thenReturn(java.util.Optional.of(target));

        ApiException ex = assertThrows(ApiException.class,
                () -> service.assignRole(2L, ERole.DEACON, null));

        assertEquals(403, ex.getStatus().value());
        assertEquals("AUTH_FORBIDDEN", ex.getCode());
        verify(roleRepository, never()).findByName(any());
        verify(userRepository, never()).save(any());
        verify(sessionCutoffService, never()).cutoffUser(any(), any(), any(), any());
    }

    @Test
    void independentSuperAdminCanStillAssignAndRevoke() {
        // The target-authorization guard is role-based: an independent (non-root) super admin
        // must still be able to govern another account.
        actor.setRoles(new HashSet<>(Set.of(Role.builder().id(3L).name(ERole.SUPER_ADMIN).build())));
        when(governanceService.isSuperAdmin(actor)).thenReturn(true);
        User target = User.builder().id(2L).username("target").accountStatus(AccountStatus.ACTIVE)
                .roles(new HashSet<>()).build();
        when(userRepository.findById(2L)).thenReturn(java.util.Optional.of(target));
        when(roleRepository.findByName(ERole.DEACON))
                .thenReturn(java.util.Optional.of(Role.builder().id(7L).name(ERole.DEACON).build()));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        service.assignRole(2L, ERole.DEACON, null);
        service.revokeRole(2L, ERole.DEACON, null);

        verify(sessionCutoffService, org.mockito.Mockito.times(2))
                .cutoffUser(eq(target), any(), eq(1L), eq("actor"));
    }
}
