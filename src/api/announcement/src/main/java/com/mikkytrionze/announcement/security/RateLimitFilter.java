package com.mikkytrionze.announcement.security;

import com.mikkytrionze.announcement.shared.exception.ErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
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
@RequiredArgsConstructor
public class RateLimitFilter extends OncePerRequestFilter {
    private final ObjectProvider<StringRedisTemplate> redisProvider;
    private final ObjectMapper mapper = new ObjectMapper();
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis != null) {
            try {
                String key = "rl:ann:" + request.getRemoteAddr() + ":" + request.getRequestURI();
                Long c = redis.opsForValue().increment(key);
                if (c != null && c == 1) redis.expire(key, Duration.ofMinutes(1));
                if (c != null && c > 120) {
                    String corr = request.getHeader("X-Correlation-ID"); if (corr==null||corr.isBlank()) corr=UUID.randomUUID().toString();
                    response.setStatus(429); response.setHeader("Retry-After","60"); response.setHeader("X-Correlation-ID",corr); response.setContentType("application/json");
                    // JSON error envelope with a fixed message; no HTML is written.
                    // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer
                    response.getWriter().write(mapper.writeValueAsString(new ErrorResponse(Instant.now(),429,"Too Many Requests","RATE_LIMITED","Rate limit exceeded",request.getRequestURI(),corr, Map.of("retryAfterSeconds",60))));
                    return;
                }
            } catch (Exception ignored) {}
        }
        filterChain.doFilter(request, response);
    }
}
