package com.mikkytrionze.auth.controller;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.application.service.AuditLogService;
import com.mikkytrionze.auth.common.infrastructure.config.RateLimitConfig;
import com.mikkytrionze.auth.common.application.service.RateLimitService;
import com.mikkytrionze.auth.user.api.StepUpController;
import com.mikkytrionze.auth.user.api.request.StepUpRequest;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * T138 trusted-surface acceptance: step-up requires an authenticated session,
 * so unknown-account (token/user desync) throws before rate-limit/audit with
 * no row, while wrong-password records one DENIED row with the authenticated
 * actor. Both share the exact 401 AUTH_STEP_UP_INVALID wire shape (T124).
 */
@ExtendWith(MockitoExtension.class)
class StepUpUnknownVsWrongPasswordTest {

    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock StringRedisTemplate redisTemplate;
    @Mock RateLimitService rateLimitService;
    @Mock RateLimitConfig rateLimitConfig;
    @Mock AuditLogService auditLogService;
    @Mock HttpServletRequest httpRequest;

    @InjectMocks
    StepUpController controller;

    private UsernamePasswordAuthenticationToken authentication(String name) {
        return new UsernamePasswordAuthenticationToken(name, null, java.util.List.of());
    }

    @Test
    void unknownAccount_throwsSameWireShapeWithNoAuditRow() {
        when(userRepository.findByUsername("ghost-user")).thenReturn(Optional.empty());

        ApiException ex = assertThrows(ApiException.class, () ->
                controller.stepUp(new StepUpRequest("anything"),
                        authentication("ghost-user"), httpRequest));

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        assertEquals("AUTH_STEP_UP_INVALID", ex.getCode());
        assertEquals("Invalid credentials", ex.getMessage());
        verify(auditLogService, never()).record(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
        verify(rateLimitService, never()).check(anyString(), anyInt(), anyInt());
    }

    @Test
    void wrongPassword_throwsSameWireShapeWithOneDeniedRow() {
        User user = User.builder().id(7L).username("known-user").password("hash").build();
        when(userRepository.findByUsername("known-user")).thenReturn(Optional.of(user));
        when(httpRequest.getRemoteAddr()).thenReturn("10.9.0.1");
        when(httpRequest.getHeader("User-Agent")).thenReturn("test");
        when(rateLimitConfig.getStepupGovernanceMaxRequests()).thenReturn(5);
        when(rateLimitConfig.getStepupGovernanceWindowMinutes()).thenReturn(15);
        when(passwordEncoder.matches("wrong", "hash")).thenReturn(false);

        ApiException ex = assertThrows(ApiException.class, () ->
                controller.stepUp(new StepUpRequest("wrong"),
                        authentication("known-user"), httpRequest));

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        assertEquals("AUTH_STEP_UP_INVALID", ex.getCode());
        assertEquals("Invalid credentials", ex.getMessage());
        verify(auditLogService).record(
                org.mockito.ArgumentMatchers.eq("AUTH_STEP_UP"),
                org.mockito.ArgumentMatchers.eq("USER"),
                org.mockito.ArgumentMatchers.eq("7"),
                org.mockito.ArgumentMatchers.eq("DENIED"),
                org.mockito.ArgumentMatchers.eq("INVALID_PASSWORD"),
                org.mockito.ArgumentMatchers.eq(7L),
                org.mockito.ArgumentMatchers.eq("known-user"),
                any(), any(), any(), any());
    }

    @Test
    void wireShapes_areIndistinguishable() {
        when(userRepository.findByUsername("ghost-user")).thenReturn(Optional.empty());
        User user = User.builder().id(7L).username("known-user").password("hash").build();
        when(userRepository.findByUsername("known-user")).thenReturn(Optional.of(user));
        when(httpRequest.getRemoteAddr()).thenReturn("10.9.0.1");
        when(httpRequest.getHeader("User-Agent")).thenReturn("test");
        when(rateLimitConfig.getStepupGovernanceMaxRequests()).thenReturn(5);
        when(rateLimitConfig.getStepupGovernanceWindowMinutes()).thenReturn(15);
        when(passwordEncoder.matches("wrong", "hash")).thenReturn(false);

        ApiException unknown = assertThrows(ApiException.class, () ->
                controller.stepUp(new StepUpRequest("anything"),
                        authentication("ghost-user"), httpRequest));
        ApiException wrong = assertThrows(ApiException.class, () ->
                controller.stepUp(new StepUpRequest("wrong"),
                        authentication("known-user"), httpRequest));

        assertEquals(unknown.getStatus(), wrong.getStatus());
        assertEquals(unknown.getCode(), wrong.getCode());
        assertEquals(unknown.getMessage(), wrong.getMessage());
    }
}
