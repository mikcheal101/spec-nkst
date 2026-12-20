package com.mikkytrionze.churchmanagement.shared.security;

import com.mikkytrionze.churchmanagement.shared.dto.response.ErrorResponse;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
public class RateLimitFilter extends OncePerRequestFilter {
    /** Production defaults. Overridable for local/E2E throughput; see app.rate-limit.* properties. */
    private static final int DEFAULT_BUDGET_PER_MINUTE = 120;
    private static final int SEARCH_BUDGET_PER_MINUTE = 600;
    private static final String SEARCH_PATH = "/api/v1/search";
    /** Single definition of the retry policy: header, body, and expiry derive from this. */
    static final int RETRY_AFTER_SECONDS = 60;
    /**
     * The limiter fails open, so it gains nothing by waiting on a degraded Redis: bound the
     * whole INCR+EXPIRE operation (not one command) far below the shared 2000ms command timeout.
     */
    static final long DEFAULT_REDIS_TIMEOUT_MS = 150;

    private final ObjectProvider<StringRedisTemplate> redisProvider;
    private final int budgetPerMinute;
    private final int searchBudgetPerMinute;
    private final long redisTimeoutMs;
    private final ObjectMapper mapper = new ObjectMapper();
    /** Virtual threads: a timed-out task may linger until the client timeout without a platform thread. */
    private final ExecutorService redisOps = Executors.newVirtualThreadPerTaskExecutor();

    @Autowired
    public RateLimitFilter(ObjectProvider<StringRedisTemplate> redisProvider,
                           @Value("${app.rate-limit.budget-per-minute:" + DEFAULT_BUDGET_PER_MINUTE + "}") int budgetPerMinute,
                           @Value("${app.rate-limit.search-budget-per-minute:" + SEARCH_BUDGET_PER_MINUTE + "}") int searchBudgetPerMinute,
                           @Value("${app.rate-limit.redis-timeout-ms:" + DEFAULT_REDIS_TIMEOUT_MS + "}") long redisTimeoutMs) {
        this.redisProvider = redisProvider;
        this.budgetPerMinute = budgetPerMinute;
        this.searchBudgetPerMinute = searchBudgetPerMinute;
        this.redisTimeoutMs = redisTimeoutMs;
    }

    /** Convenience constructor for tests and non-Spring callers: the production defaults. */
    RateLimitFilter(ObjectProvider<StringRedisTemplate> redisProvider, int budgetPerMinute, int searchBudgetPerMinute) {
        this(redisProvider, budgetPerMinute, searchBudgetPerMinute, DEFAULT_REDIS_TIMEOUT_MS);
    }

    @PreDestroy
    void shutdownRedisOps() {
        redisOps.shutdownNow();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis != null) {
            // server.forward-headers-strategy=framework makes getRemoteAddr() the real client
            // address behind nginx; prefer the authenticated principal when it is already known.
            String actor = request.getUserPrincipal() != null
                    ? request.getUserPrincipal().getName()
                    : request.getRemoteAddr();
            String key = "rl:api:" + actor + ":" + request.getRequestURI();
            int budget = request.getRequestURI() != null && request.getRequestURI().startsWith(SEARCH_PATH)
                    ? searchBudgetPerMinute
                    : budgetPerMinute;
            Long c = countRequest(redis, key, budget);
            if (c != null && c > budget) {
                writeLimited(request, response);
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    /**
     * Runs the limiter's Redis work under {@link #redisTimeoutMs}. A timeout, a rejection, or a
     * Redis failure returns {@code null}, which the caller treats as "allow": the documented
     * fail-open policy. The task itself stays bounded by the Lettuce command timeout.
     */
    private Long countRequest(StringRedisTemplate redis, String key, int budget) {
        Future<Long> counter;
        try {
            counter = redisOps.submit(() -> incrementAndArmTtl(redis, key, budget));
        } catch (RejectedExecutionException shuttingDown) {
            return null;
        }
        try {
            return counter.get(redisTimeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            counter.cancel(true);
            return null;
        } catch (ExecutionException | TimeoutException failed) {
            counter.cancel(true);
            return null;
        }
    }

    /**
     * INCR and arm the one-minute TTL. The TTL is armed on the first hit and retried while the
     * actor is over budget, so a key that lost its TTL to a failed EXPIRE self-heals on the next
     * limited request instead of locking the actor out of the URI forever; a failed EXPIRE also
     * deletes the key so the untethered counter does not survive.
     */
    private static Long incrementAndArmTtl(StringRedisTemplate redis, String key, int budget) {
        Long c = redis.opsForValue().increment(key);
        if (c != null && (c == 1 || c > budget)) {
            try {
                redis.expire(key, Duration.ofSeconds(RETRY_AFTER_SECONDS));
            } catch (RuntimeException expireFailed) {
                try {
                    redis.delete(key);
                } catch (RuntimeException deleteFailed) {
                    // Redis is unhealthy; the next over-budget request retries arming the TTL.
                }
            }
        }
        return c;
    }

    private void writeLimited(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String corr = request.getHeader("X-Correlation-ID");
        if (corr == null || corr.isBlank()) corr = UUID.randomUUID().toString();
        response.setStatus(429);
        response.setHeader("Retry-After", String.valueOf(RETRY_AFTER_SECONDS));
        response.setHeader("X-Correlation-ID", corr);
        response.setContentType("application/json");
        // T044 scoped branch: profile-contract envelope (status/error/message/requestId)
        // for /members/me/profile/** only; every other path keeps the global shape.
        if (com.mikkytrionze.churchmanagement.member.api.MemberProfileErrorEnvelope.isProfilePath(request.getRequestURI())) {
            response.getWriter().write(mapper.writeValueAsString( // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer
                    com.mikkytrionze.churchmanagement.member.api.MemberProfileErrorEnvelope.body(
                            429, "RATE_LIMITED", "Rate limit exceeded", corr, null, null)));
            return;
        }
        // JSON error envelope with a fixed message; no HTML is written.
        response.getWriter().write(mapper.writeValueAsString(ErrorResponse.builder().timestamp(Instant.now()).status(429).error("Too Many Requests").code("RATE_LIMITED").message("Rate limit exceeded").path(request.getRequestURI()).correlationId(corr).details(java.util.Map.of("retryAfterSeconds", RETRY_AFTER_SECONDS)).build())); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer
    }
}
