package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.infrastructure.config.RateLimitConfig;
import com.mikkytrionze.auth.user.application.service.RateLimitService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpStatus;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * Coverage-close test for the member {@link RateLimitService}: the source-bucket-only
 * exhaustion branch of the dual-bucket denial.
 */
@ExtendWith(MockitoExtension.class)
class MemberRateLimitServiceCoverageCloseTest {

    @Mock RateLimitConfig config;
    @Mock StringRedisTemplate redisTemplate;

    private RateLimitService service;

    @BeforeEach
    void setUp() {
        service = new RateLimitService(config, redisTemplate);
        lenient().when(config.getSigninMaxAttempts()).thenReturn(5);
        lenient().when(config.getSigninWindowMinutes()).thenReturn(15);
        lenient().when(config.getFirstLoginMaxAttempts()).thenReturn(5);
        lenient().when(config.getFirstLoginWindowMinutes()).thenReturn(1);
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void checkRotation_withSourceBucketExhausted_deniesWithRateLimited() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any()))
                .thenAnswer(inv -> {
                    List<String> keys = inv.getArgument(1);
                    return keys.get(0).contains(":source:") ? 9L : 1L;
                });

        ApiException error = assertThrows(ApiException.class,
                () -> service.checkRotation("member", "10.0.0.9"));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, error.getStatus());
        assertEquals("RATE_LIMITED", error.getCode());
    }
}
