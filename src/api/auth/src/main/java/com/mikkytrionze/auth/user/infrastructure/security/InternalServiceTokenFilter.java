package com.mikkytrionze.auth.user.infrastructure.security;

import com.mikkytrionze.auth.common.application.exception.ApiErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

/**
 * Shared service-to-service authentication for {@code /internal/**}. Nginx never routes the
 * internal prefix, so these endpoints are reachable only on the private compose network.
 * A blank configured token fails closed for every request.
 */
@Slf4j
@Component
public class InternalServiceTokenFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Internal-Service-Token";

    private final byte[] expectedToken;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public InternalServiceTokenFilter(@Value("${auth.internal.service-token:}") String expectedToken) {
        this.expectedToken = expectedToken == null
                ? new byte[0]
                : expectedToken.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !isInternalRequest(request);
    }

    /**
     * Fail closed on anything that could be routed to the internal prefix. The container's
     * servlet path is the routing-relevant value, but the raw URI is also decoded and
     * normalized so encoded slashes/backslashes and duplicated separators cannot slip past the
     * token check via a path-mapping mismatch.
     */
    static boolean isInternalRequest(HttpServletRequest request) {
        if (isInternalPath(request.getServletPath())) return true;
        String uri = request.getRequestURI();
        if (isInternalPath(uri)) return true;
        if (uri == null) return false;
        String lower = uri.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("%2f") || lower.contains("%5c") || lower.contains("%2e");
    }

    private static boolean isInternalPath(String raw) {
        if (raw == null || raw.isEmpty()) return false;
        String path;
        try {
            path = java.net.URLDecoder.decode(raw, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException malformed) {
            return true;
        }
        path = path.replace('\\', '/');
        while (path.contains("//")) path = path.replace("//", "/");
        return path.startsWith("/internal/") || path.equals("/internal");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String presented = request.getHeader(HEADER);
        if (!matches(presented)) {
            writeUnauthorized(request, response);
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean matches(String presented) {
        if (expectedToken.length == 0 || presented == null || presented.isBlank()) {
            return false;
        }
        byte[] candidate = presented.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expectedToken, candidate);
    }

    private void writeUnauthorized(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String correlationId = request.getHeader("X-Correlation-ID");
        if (correlationId == null || correlationId.isBlank()) correlationId = MDC.get("correlationId");
        if (correlationId == null || correlationId.isBlank()) correlationId = UUID.randomUUID().toString();
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType("application/json");
        response.setHeader("X-Correlation-ID", correlationId);
        ApiErrorResponse body = ApiErrorResponse.of(HttpStatus.UNAUTHORIZED.value(),
                HttpStatus.UNAUTHORIZED.getReasonPhrase(), "AUTH_UNAUTHORIZED",
                "Authentication required", request.getRequestURI(), correlationId, null);
        // JSON error envelope with a fixed message; no HTML is written.
        // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
