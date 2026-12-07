package com.mikkytrionze.auth.common.application.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.infrastructure.config.RateLimitConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * T104 (019 / FR-012): the common limiter fails CLOSED on Redis errors by
 * default. Fail-open local fallback requires the explicit policy flag
 * {@code auth.ratelimit.fail-open-enabled=true}.
 */
@ExtendWith(MockitoExtension.class)
class RateLimitServiceFailClosedTest {

    @Mock
    private RateLimitConfig config;
    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;

    private RateLimitService service() {
        return new RateLimitService(config, redisTemplate);
    }

    @Test
    void redisErrorFailsClosedWith429ByDefault() {
        when(config.getStore()).thenReturn("redis");
        when(config.isFailOpenEnabled()).thenReturn(false);
        when(redisTemplate.opsForValue()).thenThrow(new RuntimeException("redis down"));

        ApiException ex = assertThrows(ApiException.class, () -> service().check("t104:closed", 60, 1));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, ex.getStatus());
        assertEquals("RATE_LIMITED", ex.getCode());
        assertEquals(60, ex.getDetails().get("retryAfterSeconds"));
    }

    @Test
    void redisErrorFallsBackOnlyWhenFailOpenOverrideEnabled() {
        when(config.getStore()).thenReturn("redis");
        when(config.isFailOpenEnabled()).thenReturn(true);
        when(redisTemplate.opsForValue()).thenThrow(new RuntimeException("redis down"));

        assertDoesNotThrow(() -> service().check("t104:open", 60, 1));
    }

    @Test
    void overLimitDeniesWith429AndRetryAfter() {
        when(config.getStore()).thenReturn("redis");
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.increment(anyString())).thenReturn(61L);

        ApiException ex = assertThrows(ApiException.class, () -> service().check("t104:over", 60, 1));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, ex.getStatus());
        assertEquals("RATE_LIMITED", ex.getCode());
        assertEquals(60, ex.getDetails().get("retryAfterSeconds"));
    }

    @Test
    void explicitMemoryStoreKeepsLocalCounters() {
        when(config.getStore()).thenReturn("memory");

        assertDoesNotThrow(() -> service().check("t104:memory", 60, 1));
    }
}
