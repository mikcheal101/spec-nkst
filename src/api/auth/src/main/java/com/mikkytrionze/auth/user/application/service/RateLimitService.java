package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.infrastructure.config.RateLimitConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 019 per-principal plus per-source Redis rate limiter (R-04; FR-012 through FR-015).
 *
 * <p>Distinct from {@code common.application.service.RateLimitService}, which fails
 * OPEN on Redis errors via a local fallback. This limiter always uses Redis
 * counters and fails CLOSED with a 429 denial when Redis is unavailable.
 *
 * <p>Each check enforces two independent Redis-counter-with-TTL buckets (one per
 * principal, one per source). Either bucket exhausted denies the attempt with a
 * generic non-disclosing 429. A denied attempt changes no credential state and
 * writes no audit row (this service touches only Redis counters).
 */
@Slf4j
@Service("memberRateLimitService")
@RequiredArgsConstructor
public class RateLimitService {

    private static final String GENERIC_MESSAGE = "Too many requests. Please try again later.";

    /**
     * T178 (019; Odin M1) — count plus TTL in ONE server-side step. The
     * previous increment-then-expire sequence was two round-trips: when the
     * expire failed (or the process died between the calls) the key survived
     * with no TTL and the bucket never refilled — an immortal key that
     * denies legitimate traffic past the window. This Lua script runs
     * atomically on the server (INCR, plus EXPIRE on first sight), so a
     * counter without a TTL can never be left behind.
     */
    private static final RedisScript<Long> INCR_WITH_TTL = new DefaultRedisScript<>(
            "local current = redis.call('INCR', KEYS[1]) "
                    + "if current == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end "
                    + "return current",
            Long.class);

    private final RateLimitConfig config;
    private final StringRedisTemplate redisTemplate;

    public void checkSignIn(String principal, String source) {
        checkBudget("signin", principal, source,
                config.getSigninMaxAttempts(), config.getSigninWindowMinutes());
    }

    public void checkRotation(String principal, String source) {
        checkBudget("first-login", principal, source,
                config.getFirstLoginMaxAttempts(), config.getFirstLoginWindowMinutes());
    }

    private void checkBudget(String budget, String principal, String source, int maxAttempts, int windowMinutes) {
        int window = Math.max(1, windowMinutes);
        int max = Math.max(1, maxAttempts);
        long retryAfterSeconds = (long) window * 60L;
        try {
            String principalKey = key(budget, "principal", principal);
            String sourceKey = key(budget, "source", source);
            long principalCount = increment(principalKey, window);
            long sourceCount = increment(sourceKey, window);
            if (principalCount > max || sourceCount > max) {
                throw denied(retryAfterSeconds);
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Rate limit store unavailable, failing closed: {}", e.getMessage());
            throw denied(retryAfterSeconds);
        }
    }

    private long increment(String redisKey, int windowMinutes) {
        // T178 (019; Odin M1) — single atomic round-trip (see INCR_WITH_TTL):
        // no separate expire call exists to fail, so a failed check leaves no
        // immortal key and the next window starts clean. Any store failure
        // (including a null script result) fails closed via the caller.
        Long count = redisTemplate.execute(INCR_WITH_TTL, List.of(redisKey),
                String.valueOf((long) windowMinutes * 60L));
        if (count == null) {
            throw new IllegalStateException("Rate limit store returned null count");
        }
        return count;
    }

    private static String key(String budget, String dimension, String value) {
        return "rl:019:" + budget + ":" + dimension + ":" + String.valueOf(value);
    }

    private static ApiException denied(long retryAfterSeconds) {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                GENERIC_MESSAGE, Map.of("retryAfterSeconds", retryAfterSeconds));
    }
}
