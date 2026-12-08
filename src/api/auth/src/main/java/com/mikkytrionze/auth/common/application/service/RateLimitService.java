package com.mikkytrionze.auth.common.application.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.infrastructure.config.RateLimitConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
@Service
@RequiredArgsConstructor
public class RateLimitService {
    /**
     * T104 (019 / FR-012): this common limiter fails CLOSED on Redis errors.
     *
     * <p>Previously a Redis error fell back to an in-memory window counter
     * (fail-open). All remaining callers of this limiter are non-019 governance
     * surfaces ({@code SystemConfigurationController},
     * {@code AuditLogController}, {@code ProfileSecurityController},
     * {@code StepUpController}, {@code UserGovernanceService#resetCredential}).
     * The 019 member paths already use the fail-closed member limiter, so this
     * change alters no 019 behavior; it only closes the residual fail-open
     * window on the non-019 controllers.
     *
     * <p>Fail-open local fallback survives only behind the explicit policy flag
     * {@code auth.ratelimit.fail-open-enabled=true} (default {@code false}),
     * intended solely as a time-bound local/test override — never for
     * production. The explicit {@code memory} store selection keeps its local
     * counters by configuration, not by error fallback.
     *
     * <p>T128 (019; FR-012) — the time-bound risk acceptance for this flag and
     * for single-key use is recorded on
     * {@link com.mikkytrionze.auth.common.infrastructure.config.AuthPolicyConstants#DEFAULT_RATE_LIMIT_FAIL_OPEN_ENABLED}
     * (owner/rationale/expiry; sign-off GRANTED 2026-12-07, review 2027-03-07). This limiter's 019 exposure
     * is nil: A1/A2/A3/refresh use the member limiter, never this one.
     */
    private final RateLimitConfig config;
    private final StringRedisTemplate redisTemplate;
    private final ConcurrentHashMap<String, WindowCounter> local = new ConcurrentHashMap<>();

    public void check(String key, int max, int windowMinutes) {
        int retryAfter = windowMinutes * 60;
        boolean allowed;
        try {
            if ("memory".equalsIgnoreCase(config.getStore())) allowed = checkLocal(key, max, windowMinutes);
            else allowed = checkRedis(key, max, windowMinutes);
        } catch (Exception e) {
            if (config.isFailOpenEnabled()) {
                log.warn("Rate limit store unavailable, using local fallback (fail-open override enabled): {}", e.getMessage());
                allowed = checkLocal(key, max, windowMinutes);
            } else {
                log.warn("Rate limit store unavailable, failing closed: {}", e.getMessage());
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many requests", Map.of("retryAfterSeconds", retryAfter));
            }
        }
        if (!allowed) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many requests", Map.of("retryAfterSeconds", retryAfter));
        }
    }

    private boolean checkRedis(String key, int max, int windowMinutes) {
        String redisKey = "rl:" + key;
        Long count = redisTemplate.opsForValue().increment(redisKey);
        if (count != null && count == 1L) redisTemplate.expire(redisKey, Duration.ofMinutes(windowMinutes));
        return count != null && count <= max;
    }

    private boolean checkLocal(String key, int max, int windowMinutes) {
        long now = System.currentTimeMillis();
        long windowMs = Duration.ofMinutes(windowMinutes).toMillis();
        WindowCounter c = local.compute(key, (k, v) -> {
            if (v == null || now - v.windowStart >= windowMs) return new WindowCounter(now, new AtomicInteger(1));
            v.count.incrementAndGet();
            return v;
        });
        return c.count.get() <= max;
    }

    private record WindowCounter(long windowStart, AtomicInteger count) {}
}
