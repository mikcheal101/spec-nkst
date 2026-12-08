package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.infrastructure.config.RateLimitConfig;
import com.mikkytrionze.auth.user.application.service.RateLimitService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpStatus;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * T178 (019; Odin M1) — the member rate limiter counts plus arms the TTL in
 * one atomic server-side step (Lua {@code INCR}-with-{@code EXPIRE}), so a
 * failed check can never leave an immortal key behind and the next window
 * starts clean.
 */
@ExtendWith(MockitoExtension.class)
class RateLimitAtomicTtlTest {

    @Mock
    RateLimitConfig config;
    @Mock
    StringRedisTemplate redisTemplate;

    RateLimitService service;

    @BeforeEach
    void setUp() {
        service = new RateLimitService(config, redisTemplate);
        lenient().when(config.getSigninMaxAttempts()).thenReturn(5);
        lenient().when(config.getSigninWindowMinutes()).thenReturn(15);
        lenient().when(config.getFirstLoginMaxAttempts()).thenReturn(5);
        lenient().when(config.getFirstLoginWindowMinutes()).thenReturn(15);
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void checkSignIn_countsAndArmsTtlInOneAtomicRoundTrip() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any())).thenReturn(1L);

        assertDoesNotThrow(() -> service.checkSignIn("principal-1", "10.0.0.1"));

        // One script execution per bucket (principal plus source), and no
        // separate expire/increment round-trips that could partially fail.
        ArgumentCaptor<RedisScript> scripts = ArgumentCaptor.forClass(RedisScript.class);
        ArgumentCaptor<List> keys = ArgumentCaptor.forClass(List.class);
        verify(redisTemplate, times(2)).execute(scripts.capture(), keys.capture(), any());
        for (RedisScript script : scripts.getAllValues()) {
            String text = script.getScriptAsString();
            assertTrue(text.contains("INCR"), "atomic script must count, was: " + text);
            assertTrue(text.contains("EXPIRE"), "atomic script must arm the TTL in the same step, was: " + text);
        }
        assertTrue(keys.getAllValues().get(0).get(0).toString().contains(":principal:"));
        assertTrue(keys.getAllValues().get(1).get(0).toString().contains(":source:"));
        verify(redisTemplate, never()).opsForValue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void checkSignIn_failedAttemptLeavesNoImmortalKey_nextWindowSucceeds() {
        // T178: with the atomic script there is no separate expire call that
        // can fail after the increment. A failed attempt therefore persists
        // nothing, and the very next window check succeeds instead of hitting
        // an immortal key.
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any()))
                .thenThrow(new RedisConnectionFailureException("Redis down"))
                .thenReturn(1L);

        ApiException denied = assertThrows(ApiException.class,
                () -> service.checkSignIn("principal-2", "10.0.0.2"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, denied.getStatus());
        assertEquals("RATE_LIMITED", denied.getCode());

        assertDoesNotThrow(() -> service.checkSignIn("principal-2", "10.0.0.2"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void checkSignIn_nullScriptResult_failsClosed() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any())).thenReturn(null);

        ApiException denied = assertThrows(ApiException.class,
                () -> service.checkSignIn("principal-3", "10.0.0.3"));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, denied.getStatus());
        assertEquals("RATE_LIMITED", denied.getCode());
    }

    @Test
    @SuppressWarnings("unchecked")
    void checkRotation_overBudget_deniesWithRetryAfter() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any())).thenReturn(6L);

        ApiException denied = assertThrows(ApiException.class,
                () -> service.checkRotation("principal-4", "10.0.0.4"));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, denied.getStatus());
        assertEquals("RATE_LIMITED", denied.getCode());
        assertEquals(900L, ((Number) denied.getDetails().get("retryAfterSeconds")).longValue());
        verify(redisTemplate, never()).opsForValue();
        verify(redisTemplate, never()).expire(anyString(), any(java.time.Duration.class));
    }
}
