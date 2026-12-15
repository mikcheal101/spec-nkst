package com.mikkytrionze.churchmanagement.member.api;

import jakarta.servlet.http.HttpServletRequest;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * ASD-STE100 409 version-conflict envelope writer.
 *
 * <p>Pure static envelope builder for the stale-version write mapping
 * (JPA {@code @Version} race on {@code member_verification_status}).
 * Fixed vocabulary only: never echoes exception text. The 6-key shape
 * (code/correlationId/error/message/status/timestamp) mirrors the
 * decision/revoke controllers exactly, with {@code X-Correlation-ID}
 * passthrough and UUID fallback.
 */
public final class MemberVerificationVersionConflictWriter {

    /** Fixed conflict code for every stale-version write shape. */
    public static final String CODE = "VERSION_CONFLICT";

    /** Fixed fail-closed message; raw persistence text stays server-side. */
    public static final String MESSAGE = "Verification review version is stale;"
            + " read again and retry with the newest version";

    private MemberVerificationVersionConflictWriter() {
    }

    public static String resolveCorrelation(HttpServletRequest request) {
        String correlation = request.getHeader("X-Correlation-ID");
        if (correlation == null || correlation.isBlank()) {
            correlation = UUID.randomUUID().toString();
        }
        return correlation;
    }

    public static Map<String, Object> versionConflictBody(HttpStatus status, String code,
            String message, String correlation) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("correlationId", correlation);
        body.put("error", status.getReasonPhrase());
        body.put("message", message);
        body.put("status", status.value());
        body.put("timestamp", OffsetDateTime.now(ZoneOffset.UTC).toString());
        return body;
    }

    public static ResponseEntity<Map<String, Object>> staleVersionConflict(
            HttpServletRequest request) {
        String correlation = resolveCorrelation(request);
        Map<String, Object> body = versionConflictBody(HttpStatus.CONFLICT, CODE,
                MESSAGE, correlation);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .header("X-Correlation-ID", correlation).body(body);
    }
}
