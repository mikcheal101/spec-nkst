package com.mikkytrionze.churchmanagement.shared.security;

import com.mikkytrionze.churchmanagement.shared.dto.response.ErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Authenticates the Prometheus scrape target for this service.
 *
 * <p>Actuator is authenticated for every caller, including in-cluster callers. Prometheus
 * cannot mint a user JWT, so the ServiceMonitor presents a dedicated long-lived scrape
 * credential as a bearer token. The credential is compared in constant time against
 * {@code METRICS_SCRAPE_TOKEN} and only unlocks the exact {@code /actuator/prometheus}
 * path. A blank configured token fails closed.</p>
 */
@Slf4j
@Component
public class MetricsScrapeAuthFilter extends OncePerRequestFilter {

    /** Request attribute proving this request was authenticated by the scrape credential. */
    public static final String AUTHENTICATED_ATTRIBUTE =
            MetricsScrapeAuthFilter.class.getName() + ".authenticated";

    public static final String SCRAPE_PATH = "/actuator/prometheus";

    private final byte[] expectedToken;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public MetricsScrapeAuthFilter(@Value("${METRICS_SCRAPE_TOKEN:}") String expectedToken) {
        this.expectedToken = expectedToken == null
                ? new byte[0]
                : expectedToken.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !SCRAPE_PATH.equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!matches(presentedBearer(request))) {
            writeUnauthorized(request, response);
            return;
        }
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                "metrics-scraper", null, List.of(new SimpleGrantedAuthority("ROLE_METRICS_SCRAPER")));
        SecurityContextHolder.getContext().setAuthentication(authentication);
        request.setAttribute(AUTHENTICATED_ATTRIBUTE, Boolean.TRUE);
        filterChain.doFilter(request, response);
    }

    private static String presentedBearer(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith(BearerAuthScheme.BEARER_PREFIX)) return null;
        return header.substring(BearerAuthScheme.BEARER_PREFIX_LENGTH).trim();
    }

    private boolean matches(String presented) {
        if (expectedToken.length == 0 || presented == null || presented.isBlank()) {
            return false;
        }
        byte[] candidate = presented.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expectedToken, candidate);
    }

    private void writeUnauthorized(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        String correlationId = request.getHeader("X-Correlation-ID");
        if (correlationId == null || correlationId.isBlank()) correlationId = MDC.get("correlationId");
        if (correlationId == null || correlationId.isBlank()) correlationId = UUID.randomUUID().toString();
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType("application/json");
        response.setHeader("X-Correlation-ID", correlationId);
        ErrorResponse body = ErrorResponse.builder().timestamp(Instant.now()).status(HttpStatus.UNAUTHORIZED.value())
                .error(HttpStatus.UNAUTHORIZED.getReasonPhrase()).code("AUTH_UNAUTHORIZED")
                .message("Authentication required").path(request.getRequestURI())
                .correlationId(correlationId).build();
        // JSON error envelope with a fixed message; no HTML is written.
        // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
