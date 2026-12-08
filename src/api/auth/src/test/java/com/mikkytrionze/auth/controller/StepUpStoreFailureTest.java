package com.mikkytrionze.auth.controller;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.application.service.AuditLogService;
import com.mikkytrionze.auth.common.application.service.RateLimitService;
import com.mikkytrionze.auth.common.infrastructure.config.RateLimitConfig;
import com.mikkytrionze.auth.user.api.StepUpController;
import com.mikkytrionze.auth.user.api.request.StepUpRequest;
import com.mikkytrionze.auth.user.api.response.StepUpResponse;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * T181 (019; Odin M4) — step-up fails closed when the token-store write
 * fails: a 503 (not a 200), one {@code DENIED STORE_UNAVAILABLE} audit row,
 * no {@code SUCCESS} row, and no token issued.
 */
@ExtendWith(MockitoExtension.class)
class StepUpStoreFailureTest {

    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock StringRedisTemplate redisTemplate;
    @Mock ValueOperations<String, String> valueOperations;
    @Mock RateLimitService rateLimitService;
    @Mock RateLimitConfig rateLimitConfig;
    @Mock AuditLogService auditLogService;
    @Mock HttpServletRequest httpRequest;

    private StepUpController controller() {
        StepUpController controller = new StepUpController(userRepository, passwordEncoder,
                redisTemplate, rateLimitService, rateLimitConfig, auditLogService);
        ReflectionTestUtils.setField(controller, "stepUpTtlSeconds", 300L);
        when(userRepository.findByUsername("stepup-user")).thenReturn(Optional.of(
                User.builder().id(7L).username("stepup-user").password("hash").build()));
        when(httpRequest.getRemoteAddr()).thenReturn("127.0.0.1");
        when(httpRequest.getHeader("User-Agent")).thenReturn("test-agent");
        when(rateLimitConfig.getStepupGovernanceMaxRequests()).thenReturn(10);
        when(rateLimitConfig.getStepupGovernanceWindowMinutes()).thenReturn(15);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(passwordEncoder.matches("correct-password", "hash")).thenReturn(true);
        return controller;
    }

    private UsernamePasswordAuthenticationToken authentication() {
        return new UsernamePasswordAuthenticationToken("stepup-user", null, java.util.List.of());
    }

    @Test
    void storeWriteFailure_denies503WithDeniedAuditAndNoToken() {
        StepUpController controller = controller();
        doThrow(new RuntimeException("Redis down")).when(valueOperations)
                .set(anyString(), anyString(), any(Duration.class));

        ApiException error = assertThrows(ApiException.class, () ->
                controller.stepUp(new StepUpRequest("correct-password"), authentication(), httpRequest));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatus());
        assertEquals("SERVICE_UNAVAILABLE", error.getCode());
        verify(auditLogService).record(eq("AUTH_STEP_UP"), eq("USER"), eq("7"), eq("DENIED"),
                eq("STORE_UNAVAILABLE"), eq(7L), eq("stepup-user"), any(), any(), any(), any());
        verify(auditLogService, never()).record(eq("AUTH_STEP_UP"), anyString(), anyString(),
                eq("SUCCESS"), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void storeWriteSuccess_stillIssuesTokenWithSuccessAudit() {
        StepUpController controller = controller();

        ResponseEntity<StepUpResponse> response =
                controller.stepUp(new StepUpRequest("correct-password"), authentication(), httpRequest);

        assertEquals(200, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertNotNull(response.getBody().stepUpToken());
        assertEquals(300L, response.getBody().expiresIn());
        verify(valueOperations).set(anyString(), eq("7"), eq(Duration.ofSeconds(300)));
        verify(auditLogService).record(eq("AUTH_STEP_UP"), eq("USER"), eq("7"), eq("SUCCESS"),
                isNull(), eq(7L), eq("stepup-user"), any(), any(), any(), any());
    }
}
