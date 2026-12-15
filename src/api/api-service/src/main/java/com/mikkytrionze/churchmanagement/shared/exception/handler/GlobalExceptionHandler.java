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
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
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

    /**
     * T021 handoff (026-member-verification-review): an unreadable JSON body
     * on versioned decisions must fail as 400, not 500. Fixed vocabulary so
     * no parser detail leaks to the client.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleNotReadable(HttpMessageNotReadableException ex,
            HttpServletRequest request) {
        log.warn("Unreadable request body: {}", ex.getMessage());
        return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST",
                "Request body is malformed or unreadable", request, null);
    }

    /**
     * T021 handoff (026-member-verification-review): unmapped static/bulk
     * paths must fail as 404, not 500. Fixed vocabulary, no path echo.
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResource(NoResourceFoundException ex,
            HttpServletRequest request) {
        log.warn("No resource found: {}", ex.getMessage());
        return build(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found", request, null);
    }

    /**
     * T023 handoff (026-member-verification-review): unmapped bulk/verb
     * mismatches must fail as 405, not 500. Fixed vocabulary so no route or
     * payload detail leaks to the client. Keeps the bulk-approval negative
     * gate (FR-006) fail-closed on a non-4xx-safe verb mismatch.
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotAllowed(
            HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
        log.warn("Method not allowed: {}", ex.getMessage());
        return build(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED",
                "HTTP method not supported for this endpoint", request, null);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(IllegalArgumentException ex, HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", ex.getMessage(), request, null);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return build(HttpStatus.FORBIDDEN, "AUTHZ_FORBIDDEN", "Access denied", request, null);
    }

    /**
     * Identical tier denial: denied and nonexistent protected resources share
     * status, code, message, and absence of data. No existence signal leaks.
     */
    @ExceptionHandler(com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem.class)
    public ResponseEntity<ErrorResponse> handleTierDenial(
            com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem ex,
            HttpServletRequest request) {
        return build(HttpStatus.FORBIDDEN,
                com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem.CODE,
                com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem.MESSAGE,
                request, null);
    }

    /** Tier request validation failure: 400 with VALIDATION_ERROR. */
    @ExceptionHandler(com.mikkytrionze.churchmanagement.shared.exception.TierValidationException.class)
    public ResponseEntity<ErrorResponse> handleTierValidation(
            com.mikkytrionze.churchmanagement.shared.exception.TierValidationException ex,
            HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST,
                com.mikkytrionze.churchmanagement.shared.exception.TierValidationException.CODE,
                ex.getMessage(), request, null);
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

    /** Delegates to {@link GlobalExceptionHandlerSupport}; kept for compatibility. */
    static Map<String, Object> conflictDetails(com.mikkytrionze.churchmanagement.shared.exception.ConflictException ex) {
        return GlobalExceptionHandlerSupport.conflictDetails(ex);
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
        return GlobalExceptionHandlerSupport.containsAny(rawMessage, knownConstraintNames);
    }

    private ResponseEntity<ErrorResponse> build(HttpStatus status, String code, String message, HttpServletRequest request, Map<String, Object> details) {
        return GlobalExceptionHandlerSupport.build(status, code, message, request, details);
    }
}
