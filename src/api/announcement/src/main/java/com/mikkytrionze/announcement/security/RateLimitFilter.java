package com.mikkytrionze.announcement.security;

import com.mikkytrionze.announcement.shared.exception.ErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Component
public class RateLimitFilter extends OncePerRequestFilter {
    /** Production default. Overridable for local/E2E throughput; see app.rate-limit.* properties. */
    private static final int DEFAULT_BUDGET_PER_MINUTE = 120;

    /** Redis key namespace for per-client per-path counters. */
    static final String RATE_LIMIT_KEY_PREFIX = "rl:ann:";
    /** Retry signal sent to limited clients, in seconds (header, body, and window derive from this). */
    static final int RETRY_AFTER_SECONDS = 60;
    /** Retry window applied to the Redis counter expiry. */
    private static final Duration RETRY_WINDOW = Duration.ofSeconds(RETRY_AFTER_SECONDS);

    private final ObjectProvider<StringRedisTemplate> redisProvider;
    private final int budgetPerMinute;
    private final ObjectMapper mapper = new ObjectMapper();

    public RateLimitFilter(ObjectProvider<StringRedisTemplate> redisProvider,
                           @Value("${app.rate-limit.budget-per-minute:" + DEFAULT_BUDGET_PER_MINUTE + "}") int budgetPerMinute) {
        this.redisProvider = redisProvider;
        this.budgetPerMinute = budgetPerMinute;
    }

    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis != null) {
            try {
                String key = RATE_LIMIT_KEY_PREFIX + request.getRemoteAddr() + ":" + request.getRequestURI();
                Long c = redis.opsForValue().increment(key);
                if (c != null && c == 1) redis.expire(key, RETRY_WINDOW);
                if (c != null && c > budgetPerMinute) {
                    String corr = request.getHeader("X-Correlation-ID"); if (corr==null||corr.isBlank()) corr=UUID.randomUUID().toString();
                    response.setStatus(429); response.setHeader("Retry-After", String.valueOf(RETRY_AFTER_SECONDS)); response.setHeader("X-Correlation-ID",corr); response.setContentType("application/json");
                    // JSON error envelope with a fixed message; no HTML is written.
                    // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer
                    response.getWriter().write(mapper.writeValueAsString(new ErrorResponse(Instant.now(),429,"Too Many Requests","RATE_LIMITED","Rate limit exceeded",request.getRequestURI(),corr, Map.of("retryAfterSeconds",RETRY_AFTER_SECONDS))));
                    return;
                }
            } catch (Exception ignored) {}
        }
        filterChain.doFilter(request, response);
    }
}
