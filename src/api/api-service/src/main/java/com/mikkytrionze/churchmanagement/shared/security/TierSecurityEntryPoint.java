package com.mikkytrionze.churchmanagement.shared.security;

import com.mikkytrionze.churchmanagement.shared.dto.response.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Instant;
import java.util.UUID;

/**
 * Tier-aware authentication entry point. Unauthenticated tier calls receive
 * the standard 401 body; the blocked-attempt audit is delegated to
 * {@link TierBlockedAttemptAuditWriter} and never changes the 401 outcome.
 */
@Component
public class TierSecurityEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final TierBlockedAttemptAuditWriter blockedAttempts;

    public TierSecurityEntryPoint(TierBlockedAttemptAuditWriter blockedAttempts) {
        this.blockedAttempts = blockedAttempts;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        String correlationId = request.getHeader("X-Correlation-ID");
        if (correlationId == null || correlationId.isBlank()) correlationId = MDC.get("correlationId");
        if (correlationId == null || correlationId.isBlank()) correlationId = UUID.randomUUID().toString();
        blockedAttempts.recordBlockedAttempt(request, correlationId);
        if (com.mikkytrionze.churchmanagement.member.api.MemberProfileErrorEnvelope.isProfilePath(request.getRequestURI())) {
            response.setStatus(HttpStatus.UNAUTHORIZED.value());
            response.setContentType("application/json");
            response.setHeader("X-Correlation-ID", correlationId);
            // Fixed-schema JSON envelope rendered via Jackson, which JSON-escapes every
            // string value; the only request-derived value is the correlation ID. No HTML
            // is written, so direct-writer XSS does not apply (same waiver as RateLimitFilter).
            response.getWriter().write(objectMapper.writeValueAsString( // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer
                    com.mikkytrionze.churchmanagement.member.api.MemberProfileErrorEnvelope.body(
                            HttpStatus.UNAUTHORIZED.value(), "UNAUTHENTICATED",
                            "Authentication required", correlationId, null, null)));
            return;
        }
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType("application/json");
        response.setHeader("X-Correlation-ID", correlationId);
        ErrorResponse body = ErrorResponse.builder().timestamp(Instant.now())
                .status(HttpStatus.UNAUTHORIZED.value()).error(HttpStatus.UNAUTHORIZED.getReasonPhrase())
                .code("AUTH_UNAUTHORIZED").message("Authentication required")
                .path(request.getRequestURI()).correlationId(correlationId).build();
        // Fixed-schema ErrorResponse rendered via Jackson with Content-Type application/json;
        // request-derived path/correlationId values are JSON-escaped by the serializer. No HTML
        // is written, so direct-writer XSS does not apply (same waiver as RateLimitFilter).
        response.getWriter().write(objectMapper.writeValueAsString(body)); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer
    }
}
