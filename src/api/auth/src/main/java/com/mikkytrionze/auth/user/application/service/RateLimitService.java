package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.infrastructure.config.RateLimitConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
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
        Long count = redisTemplate.opsForValue().increment(redisKey);
        if (count != null && count == 1L) {
            try {
                redisTemplate.expire(redisKey, Duration.ofMinutes(windowMinutes));
            } catch (Exception e) {
                log.warn("Rate limit TTL set failed, failing closed: {}", e.getMessage());
                throw e;
            }
        }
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
