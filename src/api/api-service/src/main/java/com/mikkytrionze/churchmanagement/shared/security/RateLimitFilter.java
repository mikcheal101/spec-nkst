package com.mikkytrionze.churchmanagement.shared.security;

import com.mikkytrionze.churchmanagement.shared.dto.response.ErrorResponse;
import com.mikkytrionze.churchmanagement.shared.exception.RateLimitException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Component
public class RateLimitFilter extends OncePerRequestFilter {
    /** Production defaults. Overridable for local/E2E throughput; see app.rate-limit.* properties. */
    private static final int DEFAULT_BUDGET_PER_MINUTE = 120;
    private static final int SEARCH_BUDGET_PER_MINUTE = 600;
    private static final String SEARCH_PATH = "/api/v1/search";
    /** Single definition of the retry policy: header, body, and expiry derive from this. */
    static final int RETRY_AFTER_SECONDS = 60;

    private final ObjectProvider<StringRedisTemplate> redisProvider;
    private final int budgetPerMinute;
    private final int searchBudgetPerMinute;
    private final ObjectMapper mapper = new ObjectMapper();

    public RateLimitFilter(ObjectProvider<StringRedisTemplate> redisProvider,
                           @Value("${app.rate-limit.budget-per-minute:" + DEFAULT_BUDGET_PER_MINUTE + "}") int budgetPerMinute,
                           @Value("${app.rate-limit.search-budget-per-minute:" + SEARCH_BUDGET_PER_MINUTE + "}") int searchBudgetPerMinute) {
        this.redisProvider = redisProvider;
        this.budgetPerMinute = budgetPerMinute;
        this.searchBudgetPerMinute = searchBudgetPerMinute;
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
            try {
                Long c = redis.opsForValue().increment(key);
                if (c != null && c == 1) redis.expire(key, Duration.ofSeconds(RETRY_AFTER_SECONDS));
                if (c != null && c > budget) {
                    String corr = request.getHeader("X-Correlation-ID");
                    if (corr == null || corr.isBlank()) corr = UUID.randomUUID().toString();
                    response.setStatus(429); response.setHeader("Retry-After", String.valueOf(RETRY_AFTER_SECONDS)); response.setHeader("X-Correlation-ID",corr); response.setContentType("application/json");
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
                    return;
                }
            } catch (Exception ignored) {}
        }
        filterChain.doFilter(request, response);
    }
}
