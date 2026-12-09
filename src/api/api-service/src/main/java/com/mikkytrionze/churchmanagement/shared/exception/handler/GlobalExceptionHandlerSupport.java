package com.mikkytrionze.churchmanagement.shared.exception.handler;

import com.mikkytrionze.churchmanagement.shared.dto.response.ErrorResponse;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Response-building and conflict-mapping helpers for {@link GlobalExceptionHandler}.
 *
 * <p>Extracted from {@code GlobalExceptionHandler} (T088 file-ceiling split):
 * pure static-method move with zero behavior change. Handler methods keep
 * their annotations and delegate here.
 */
final class GlobalExceptionHandlerSupport {

    private GlobalExceptionHandlerSupport() {
    }

    /**
     * T152 (019-member-mobile-onboarding, FR-121): legacy {@code /api/v1/profile}
     * 409 exact signals must carry {@code details.conflictingField} so clients can
     * highlight the field without parsing message text. Safety net mirroring the
     * auth {@code conflictDetails} mapping: {@code PHONE_CONFLICT}/
     * {@code PHONE_ALREADY_EXISTS} to {@code phone}, {@code EMAIL_CONFLICT}/
     * {@code EMAIL_ALREADY_EXISTS} to {@code email}. {@code MEMBER_*} codes are
     * left intact (sibling-owned member vocabulary).
     */
    static Map<String, Object> conflictDetails(ConflictException ex) {
        String field = switch (ex.getCode() == null ? "" : ex.getCode()) {
            case "PHONE_CONFLICT", "PHONE_ALREADY_EXISTS" -> "phone";
            case "EMAIL_CONFLICT", "EMAIL_ALREADY_EXISTS" -> "email";
            default -> null;
        };
        if (field == null) {
            return null;
        }
        return Map.of("conflictingField", field);
    }

    static boolean containsAny(String rawMessage, Set<String> knownConstraintNames) {
        return knownConstraintNames.stream().anyMatch(rawMessage::contains);
    }

    static ResponseEntity<ErrorResponse> build(HttpStatus status, String code, String message,
                                               HttpServletRequest request, Map<String, Object> details) {
        String correlationId = request.getHeader("X-Correlation-ID");
        if (correlationId == null || correlationId.isBlank()) correlationId = MDC.get("correlationId");
        if (correlationId == null || correlationId.isBlank()) correlationId = UUID.randomUUID().toString();
        ErrorResponse body = ErrorResponse.builder()
                .timestamp(Instant.now())
                .status(status.value())
                .error(status.getReasonPhrase())
                .code(code)
                .message(message)
                .path(request.getRequestURI())
                .correlationId(correlationId)
                .details(details == null || details.isEmpty() ? null : details)
                .build();
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(status).header("X-Correlation-ID", correlationId);
        if (status == HttpStatus.TOO_MANY_REQUESTS && details != null && details.get("retryAfterSeconds") instanceof Number n) {
            builder.header("Retry-After", String.valueOf(n.intValue()));
        }
        return builder.body(body);
    }
}
