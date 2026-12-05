package com.mikkytrionze.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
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
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
class UserGovernanceConcurrencyTest {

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
        User actor = User.builder().id(1L).username("actor").accountStatus(AccountStatus.ACTIVE)
                .roles(new HashSet<>(Set.of(Role.builder().id(1L).name(ERole.PASTOR).build())))
                .permissions(new HashSet<>()).build();
        when(userRepository.findByUsername("actor")).thenReturn(Optional.of(actor));
        when(userRepository.findById(1L)).thenReturn(Optional.of(actor));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void twoParallelSelfAssignmentsAreBothDeniedWithNoRoleWrite() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Boolean>> calls = List.of(
                    () -> denied(start),
                    () -> denied(start));
            Future<Boolean> first = pool.submit(calls.get(0));
            Future<Boolean> second = pool.submit(calls.get(1));
            start.countDown();

            assertEquals(true, first.get());
            assertEquals(true, second.get());
        } finally {
            pool.shutdownNow();
        }

        verify(roleRepository, never()).findByName(any());
        verify(userRepository, never()).save(any());
        verify(sessionCutoffService, never()).cutoffUser(any(), any(), any(), any());
        verify(auditLogService, times(2)).record(eq("USER_ROLE_CHANGE"), eq("USER"), eq("1"),
                eq("DENIED"), eq("SELF_ROLE_CHANGE_FORBIDDEN"), eq(1L), eq("actor"),
                any(), any(), any(), any());
        verify(auditLogService, never()).record(eq("USER_ROLE_ASSIGNED"), any(), any(),
                eq("SUCCESS"), any(), any(), any(), any(), any(), any(), any());
    }

    private Boolean denied(CountDownLatch start) throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("actor", "n"));
        start.await();
        try {
            service.assignRole(1L, ERole.DEACON, null);
            return false;
        } catch (ApiException ex) {
            return ex.getStatus().value() == 403
                    && "SELF_ROLE_CHANGE_FORBIDDEN".equals(ex.getCode());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
