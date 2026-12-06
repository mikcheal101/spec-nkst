package com.mikkytrionze.auth.hygiene;

import com.mikkytrionze.auth.common.application.service.AuditLogService;
import com.mikkytrionze.auth.common.application.service.RateLimitService;
import com.mikkytrionze.auth.common.infrastructure.config.AuthPolicyConstants;
import com.mikkytrionze.auth.common.infrastructure.config.RateLimitConfig;
import com.mikkytrionze.auth.user.api.StepUpController;
import com.mikkytrionze.auth.user.api.request.StepUpRequest;
import com.mikkytrionze.auth.user.api.response.StepUpResponse;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * T032 targeted test for HYG-US3-MAG-019: the step-up TTL resolves from configuration
 * ({@code auth.stepup.ttl-seconds}, default 300) and drives both the Redis expiry and
 * the {@code expiresIn} response field. Response semantics are unchanged.
 */
@ExtendWith(MockitoExtension.class)
class StepUpTtlExternalizationTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;
    @Mock
    private RateLimitService rateLimitService;
    @Mock
    private RateLimitConfig rateLimitConfig;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private HttpServletRequest request;
    @Mock
    private Authentication authentication;

    @Test
    void defaultTtlMatchesDocumentedPolicy() {
        StepUpController controller = controllerWithTtl(AuthPolicyConstants.DEFAULT_STEP_UP_TTL_SECONDS);

        StepUpResponse body = stepUp(controller);

        assertEquals(300L, body.expiresIn(), "default step-up TTL resolves to the documented 300 seconds");
        assertNotNull(body.stepUpToken());
    }

    @Test
    void overriddenTtlDrivesRedisExpiryAndResponse() {
        StepUpController controller = controllerWithTtl(600L);

        StepUpResponse body = stepUp(controller);

        assertEquals(600L, body.expiresIn(), "overridden TTL must surface in the response");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Duration> ttl = ArgumentCaptor.forClass(Duration.class);
        verify(valueOperations).set(anyString(), eq("7"), ttl.capture());
        assertEquals(Duration.ofSeconds(600), ttl.getValue(), "overridden TTL must drive the Redis expiry");
    }

    private StepUpController controllerWithTtl(long ttlSeconds) {
        StepUpController controller = new StepUpController(userRepository, passwordEncoder, redisTemplate,
                rateLimitService, rateLimitConfig, auditLogService);
        ReflectionTestUtils.setField(controller, "stepUpTtlSeconds", ttlSeconds);
        when(userRepository.findByUsername("stepup-user")).thenReturn(Optional.of(
                User.builder().id(7L).username("stepup-user").password("hash").build()));
        when(authentication.getName()).thenReturn("stepup-user");
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(rateLimitConfig.getStepupGovernanceMaxRequests()).thenReturn(10);
        when(rateLimitConfig.getStepupGovernanceWindowMinutes()).thenReturn(15);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(passwordEncoder.matches("correct-password", "hash")).thenReturn(true);
        return controller;
    }

    private StepUpResponse stepUp(StepUpController controller) {
        StepUpRequest body = new StepUpRequest();
        body.setPassword("correct-password");
        ResponseEntity<StepUpResponse> response = controller.stepUp(body, authentication, request);
        assertEquals(200, response.getStatusCode().value());
        assertNotNull(response.getBody());
        return response.getBody();
    }
}
