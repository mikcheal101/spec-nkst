package com.mikkytrionze.auth.common.application.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    // T099 (019 residual) — scope note for the residual AUTH_* emitters below. The 019
    // A1/A2/A3 operations throw bare contract codes explicitly via ApiException
    // (INVALID_CREDENTIALS, TEMPORARY_PASSWORD_EXPIRED, VALIDATION_FAILED, RATE_LIMITED,
    // UNAUTHENTICATED, ROTATION_* — handled by handleApiException untouched above), so
    // these framework-fallback branches never face 019 mobile flows. They are explicitly
    // scoped as pre-019 admin/legacy mappings (011 identity-credentials contract) and
    // retained unchanged under the additive-only rule: BadCredentialsException stays
    // AUTH_INVALID_CREDENTIALS, Disabled/Locked stays AUTH_ACCOUNT_NOT_ELIGIBLE, and the
    // generic AuthenticationException stays AUTH_UNAUTHORIZED. Changing them globally
    // would break pre-019 consumers pinning those codes.

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiErrorResponse> handleApiException(ApiException ex, HttpServletRequest request) {
        return build(ex.getStatus(), ex.getCode(), ex.getMessage(), request, conflictDetails(ex));
    }

    /**
     * T136 (FR-121): auth profile 409 exact signals must carry
     * {@code details.conflictingField} so {@code PUT
     * /api/v1/auth/onboarding/profile} clients can highlight the field
     * without parsing message text. The service already sets it; this is a
     * safety net for any direct {@code ApiException} throw that forgot it:
     * {@code PHONE_CONFLICT}/{@code PHONE_ALREADY_EXISTS} → {@code phone},
     * {@code EMAIL_CONFLICT}/{@code EMAIL_ALREADY_EXISTS} → {@code email}.
     * {@code MEMBER_*} codes are left intact (sibling-owned api-service
     * vocabulary). There is no sibling profile advice in auth (single
     * {@code @RestControllerAdvice}), so ordering is not a factor.
     */
    public static Map<String, Object> conflictDetails(ApiException ex) {
        Map<String, Object> details = ex.getDetails();
        String field = switch (ex.getCode() == null ? "" : ex.getCode()) {
            case "PHONE_CONFLICT", "PHONE_ALREADY_EXISTS" -> "phone";
            case "EMAIL_CONFLICT", "EMAIL_ALREADY_EXISTS" -> "email";
            default -> null;
        };
        if (field == null) {
            return details;
        }
        if (details != null && details.containsKey("conflictingField")) {
            return details;
        }
        Map<String, Object> enriched = new LinkedHashMap<>();
        if (details != null) {
            enriched.putAll(details);
        }
        enriched.put("conflictingField", field);
        return enriched;
    }

    // T160 (019; FR-112) — framework validation surface. Blank refresh /
    // sign-out bodies reach this `@Valid` fallback as `400 VALIDATION_ERROR`
    // (pre-019 surface, additive-only retained), distinct from the manual A3 /
    // sign-in `422 VALIDATION_FAILED` shape. Pinned by GlobalExceptionHandlerTest
    // and AuthContractIntegrationTest refresh/sign-out blank-body cases.
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("fieldErrors", ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> Map.of("field", fe.getField(), "message", String.valueOf(fe.getDefaultMessage())))
                .collect(Collectors.toList()));
        return build(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Request validation failed", request, details);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleConstraint(ConstraintViolationException ex, HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Request validation failed", request, Map.of("violations", ex.getConstraintViolations().size()));
    }

    @ExceptionHandler({BadCredentialsException.class})
    public ResponseEntity<ApiErrorResponse> handleBadCredentials(Exception ex, HttpServletRequest request) {
        return build(HttpStatus.UNAUTHORIZED, "AUTH_INVALID_CREDENTIALS", "Invalid credentials", request, null);
    }

    @ExceptionHandler({DisabledException.class, LockedException.class})
    public ResponseEntity<ApiErrorResponse> handleAccountState(AuthenticationException ex, HttpServletRequest request) {
        return build(HttpStatus.UNAUTHORIZED, "AUTH_ACCOUNT_NOT_ELIGIBLE", "Account is not eligible for authentication", request, null);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return build(HttpStatus.FORBIDDEN, "AUTHZ_FORBIDDEN", "Access denied", request, null);
    }

    /**
     * T190 (019; Odin L3) — last-resort concurrent-duplicate mapping. Contact
     * conflicts raised inside the profile flow are attributed by
     * {@code OnboardingService} (same 409 code plus
     * {@code details.conflictingField} shape as the pre-check path); this
     * handler only keeps any other integrity violation — one that escapes
     * attribution — from leaking as a 500. Deliberately field-agnostic: the
     * service layer owns attribution because only it knows the write intent.
     */
    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleDataIntegrity(
            org.springframework.dao.DataIntegrityViolationException ex, HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, "PROFILE_CONFLICT",
                "The request conflicts with an existing record", request, null);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiErrorResponse> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
        return build(HttpStatus.UNAUTHORIZED, "AUTH_UNAUTHORIZED", "Authentication required", request, null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleGeneric(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception", ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "An unexpected error occurred", request, null);
    }

    private ResponseEntity<ApiErrorResponse> build(HttpStatus status, String code, String message, HttpServletRequest request, Map<String, Object> details) {
        String correlationId = request.getHeader("X-Correlation-ID");
        if (correlationId == null || correlationId.isBlank()) correlationId = MDC.get("correlationId");
        if (correlationId == null || correlationId.isBlank()) correlationId = UUID.randomUUID().toString();
        ApiErrorResponse body = ApiErrorResponse.of(status.value(), status.getReasonPhrase(), code, message, request.getRequestURI(), correlationId, details);
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(status).header("X-Correlation-ID", correlationId);
        // T180 (019; Odin M3) — Retry-After is emitted for 429 (rate-limited)
        // and for 503 (temporarily unavailable, e.g. a logout whose blacklist
        // write failed) whenever details carry retryAfterSeconds, so clients
        // retry the whole operation after the same signal on either status.
        if ((status == HttpStatus.TOO_MANY_REQUESTS || status == HttpStatus.SERVICE_UNAVAILABLE)
                && details != null && details.get("retryAfterSeconds") instanceof Number seconds) {
            builder.header("Retry-After", String.valueOf(seconds.intValue()));
        }
        return builder.body(body);
    }
}
