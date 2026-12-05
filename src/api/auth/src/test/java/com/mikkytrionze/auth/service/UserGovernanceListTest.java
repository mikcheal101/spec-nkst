package com.mikkytrionze.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.application.service.AuditLogService;
import com.mikkytrionze.auth.common.application.service.StepUpGuardService;
import com.mikkytrionze.auth.common.application.service.SuperAdminGovernanceService;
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
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class UserGovernanceListTest {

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

    @BeforeEach
    void setUp() {
        service = new UserGovernanceService(userRepository, roleRepository, permissionService,
                sessionCutoffService, auditLogService, stepUpGuardService, governanceService,
                new SimpleMeterRegistry(), passwordEncoder, credentialLifecycleService,
                rateLimitService, rateLimitConfig, phoneNumberNormalizer);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("actor", "n"));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private User user(long id, ERole role) {
        return User.builder().id(id).username("user-" + id).accountStatus(AccountStatus.ACTIVE)
                .roles(new HashSet<>(Set.of(Role.builder().id(role.ordinal() + 1L).name(role).build())))
                .permissions(new HashSet<>()).build();
    }

    @Test
    void superAdminSeesEveryAccount() {
        User actor = user(1L, ERole.SUPER_ADMIN);
        when(userRepository.findByUsername("actor")).thenReturn(Optional.of(actor));
        when(governanceService.isSuperAdmin(actor)).thenReturn(true);
        when(userRepository.findAll()).thenReturn(List.of(actor, user(2L, ERole.PASTOR)));

        var rows = service.listUsers();

        assertThat(rows).extracting(UserGovernanceService.ManagedUserResponse::id)
                .containsExactly("1", "2");
    }

    @Test
    void nonSuperAdminChurchAdministratorGetsAnEmptyGovernanceList() {
        User actor = user(1L, ERole.CHURCH_ADMIN);
        when(userRepository.findByUsername("actor")).thenReturn(Optional.of(actor));
        when(governanceService.isSuperAdmin(actor)).thenReturn(false);

        assertThat(service.listUsers()).isEmpty();
    }

    @Test
    void nonSuperAdminPastorKeepsTheExistingSelfOnlyResult() {
        User actor = user(1L, ERole.PASTOR);
        when(userRepository.findByUsername("actor")).thenReturn(Optional.of(actor));
        when(governanceService.isSuperAdmin(actor)).thenReturn(false);

        assertThat(service.listUsers()).extracting(UserGovernanceService.ManagedUserResponse::id)
                .containsExactly("1");
    }

    @Test
    void getSelfStillWorksWhileGetOtherStaysDenied() {
        User actor = user(1L, ERole.CHURCH_ADMIN);
        User other = user(2L, ERole.PASTOR);
        when(userRepository.findByUsername("actor")).thenReturn(Optional.of(actor));
        when(userRepository.findById(1L)).thenReturn(Optional.of(actor));
        when(userRepository.findById(2L)).thenReturn(Optional.of(other));
        when(governanceService.isSuperAdmin(actor)).thenReturn(false);

        assertThat(service.getUser(1L).id()).isEqualTo("1");

        ApiException ex = assertThrows(ApiException.class, () -> service.getUser(2L));
        assertEquals(403, ex.getStatus().value());
        assertEquals("AUTH_FORBIDDEN", ex.getCode());
    }
}
