package com.mikkytrionze.churchmanagement.shared.exception.handler;

import com.mikkytrionze.churchmanagement.shared.dto.response.ErrorResponse;
import com.mikkytrionze.churchmanagement.shared.exception.BadRequestException;
import com.mikkytrionze.churchmanagement.shared.exception.KafkaMessagingException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Set<String> ASSIGNMENT_CONSTRAINT_NAMES =
            Set.of("uk_scaa_active_church_assignee");
    private static final Set<String> CHURCH_NAME_CONSTRAINT_NAMES =
            Set.of("uk_church_parent_active_name", "uk_church_parent_normalized_name");

    /**
     * Fixed response vocabulary for the messaging failure path, whose exception text is
     * otherwise unbounded (HYG-US3-LEAK-004). Broker detail stays in the server log line
     * only; the client body never echoes raw exception text. The not-found, bad-request,
     * and illegal-argument handlers intentionally keep echoing their service-constructed
     * messages: every current throw site uses fixed vocabulary (resource names, fixed
     * rule text), which the contract tests and the route baseline pin (FR-010). Silent
     * unification to fixed text would break those gates with no new redaction benefit;
     * hardening the residual framework-IAE cases needs boundary validation, which is a
     * contract change for owner approval, not hygiene cleanup.
     */
    private static final String MESSAGING_UNAVAILABLE_MESSAGE =
            "Messaging service temporarily unavailable. Please try again later.";

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFoundException(ResourceNotFoundException ex, HttpServletRequest request) {
        log.warn("Resource not found: {}", ex.getMessage());
        return build(HttpStatus.NOT_FOUND, "NOT_FOUND", ex.getMessage(), request, null);
    }

    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ErrorResponse> handleBadException(BadRequestException ex, HttpServletRequest request) {
        log.warn("Bad request: {}", ex.getMessage());
        return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", ex.getMessage(), request, null);
    }

    @ExceptionHandler(KafkaMessagingException.class)
    public ResponseEntity<ErrorResponse> handleKafkaMessagingException(KafkaMessagingException ex, HttpServletRequest request) {
        log.error("Kafka messaging failure: {}", ex.getMessage());
        return build(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", MESSAGING_UNAVAILABLE_MESSAGE, request, null);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidationException(MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("fieldErrors", ex.getBindingResult().getFieldErrors().stream()
                .map(error -> Map.of("field", error.getField(), "message", String.valueOf(error.getDefaultMessage())))
                .collect(Collectors.toList()));
        return build(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Request validation failed", request, details);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(IllegalArgumentException ex, HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", ex.getMessage(), request, null);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return build(HttpStatus.FORBIDDEN, "AUTHZ_FORBIDDEN", "Access denied", request, null);
    }

    @ExceptionHandler(com.mikkytrionze.churchmanagement.shared.exception.SelfTargetNotAllowedException.class)
    public ResponseEntity<ErrorResponse> handleSelfTarget(
            com.mikkytrionze.churchmanagement.shared.exception.SelfTargetNotAllowedException ex,
            HttpServletRequest request) {
        log.warn("Self-target denied: code={}, correlationId={}", ex.getCode(), MDC.get("correlationId"));
        return build(HttpStatus.FORBIDDEN, ex.getCode(), ex.getMessage(), request, null);
    }

    @ExceptionHandler(com.mikkytrionze.churchmanagement.shared.exception.SelfRoleChangeNotAllowedException.class)
    public ResponseEntity<ErrorResponse> handleSelfRoleChange(
            com.mikkytrionze.churchmanagement.shared.exception.SelfRoleChangeNotAllowedException ex,
            HttpServletRequest request) {
        log.warn("Self-role change denied: code={}, correlationId={}", ex.getCode(), MDC.get("correlationId"));
        return build(HttpStatus.FORBIDDEN, ex.getCode(), ex.getMessage(), request, null);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErrorResponse> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
        return build(HttpStatus.UNAUTHORIZED, "AUTH_UNAUTHORIZED", "Authentication required", request, null);
    }

    @ExceptionHandler(com.mikkytrionze.churchmanagement.shared.exception.RateLimitException.class)
    public ResponseEntity<ErrorResponse> handleRateLimit(com.mikkytrionze.churchmanagement.shared.exception.RateLimitException ex, HttpServletRequest request) {
        return build(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", ex.getMessage(), request, Map.of("retryAfterSeconds", ex.getRetryAfterSeconds()));
    }

    @ExceptionHandler(com.mikkytrionze.churchmanagement.shared.exception.ConflictException.class)
    public ResponseEntity<ErrorResponse> handleConflict(com.mikkytrionze.churchmanagement.shared.exception.ConflictException ex, HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, ex.getCode(), ex.getMessage(), request, conflictDetails(ex));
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
    static Map<String, Object> conflictDetails(com.mikkytrionze.churchmanagement.shared.exception.ConflictException ex) {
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

    @ExceptionHandler(com.mikkytrionze.churchmanagement.search.domain.exception.SearchException.class)
    public ResponseEntity<ErrorResponse> handleSearch(
            com.mikkytrionze.churchmanagement.search.domain.exception.SearchException ex,
            HttpServletRequest request) {
        log.warn("Search request rejected: code={}", ex.getCode());
        return build(ex.getCode().status(), ex.getCode().name(), ex.getMessage(), request, null);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex, HttpServletRequest request) {
        String message = "Request conflicts with existing data";
        String code = "CONFLICT";
        String raw = ex.getMostSpecificCause() != null ? ex.getMostSpecificCause().getMessage() : ex.getMessage();
        if (raw != null) {
            String lower = raw.toLowerCase();
            if (containsAny(lower, ASSIGNMENT_CONSTRAINT_NAMES)) {
                message = "Administrator assignment already exists for this user and church scope.";
                code = "ASSIGNMENT_DUPLICATE";
            } else if (containsAny(lower, CHURCH_NAME_CONSTRAINT_NAMES)) {
                message = "A sub-church with the same name already exists under the selected parent church.";
                code = "SUBCHURCH_DUPLICATE";
            }
        }
        return build(HttpStatus.CONFLICT, code, message, request, null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGenericException(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception: {}", ex.getMessage(), ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "An unexpected error occurred. Please try again later.", request, null);
    }

    private boolean containsAny(String rawMessage, Set<String> knownConstraintNames) {
        return knownConstraintNames.stream().anyMatch(rawMessage::contains);
    }

    private ResponseEntity<ErrorResponse> build(HttpStatus status, String code, String message, HttpServletRequest request, Map<String, Object> details) {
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
