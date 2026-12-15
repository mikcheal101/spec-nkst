package com.mikkytrionze.churchmanagement.member.api;

import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationService;
import jakarta.persistence.OptimisticLockException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Contract envelope mapping for the verification controllers.
 *
 * <p>Scoped to the verification controllers only; the shared
 * {@code GlobalExceptionHandler} keeps its own vocabulary for the other
 * surfaces. Highest precedence preserves the previous controller-local
 * handler behavior exactly.
 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {
        MemberVerificationController.class,
        MemberVerificationDecisionController.class,
        MemberVerificationReviewController.class,
        MemberVerificationRevokeController.class
})
public class MemberVerificationExceptionHandler {

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> handleReviewScopeDenied(
            AccessDeniedException ex, HttpServletRequest request) {
        String correlation = request.getHeader("X-Correlation-ID");
        if (correlation == null || correlation.isBlank()) {
            correlation = UUID.randomUUID().toString();
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", "AUTHZ_FORBIDDEN");
        body.put("correlationId", correlation);
        body.put("error", "Forbidden");
        body.put("message", "Access denied");
        body.put("status", HttpStatus.FORBIDDEN.value());
        body.put("timestamp", OffsetDateTime.now(ZoneOffset.UTC).toString());
        log.warn("Verification review scope denied -> 403 AUTHZ_FORBIDDEN");
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .header("X-Correlation-ID", correlation).body(body);
    }

    @ExceptionHandler(MemberProfileService.UnauthenticatedException.class)
    public ResponseEntity<Map<String, Object>> handleUnauthenticated(
            MemberProfileService.UnauthenticatedException ex, HttpServletRequest request) {
        return contractError(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED",
                "Authentication required", request, Map.of());
    }

    @ExceptionHandler(MemberVerificationService.VerificationAdminOnlyException.class)
    public ResponseEntity<Map<String, Object>> handleAdminOnly(
            MemberVerificationService.VerificationAdminOnlyException ex,
            HttpServletRequest request) {
        return contractError(HttpStatus.FORBIDDEN, "ADMIN_ONLY", ex.getMessage(), request,
                Map.of());
    }

    @ExceptionHandler({
        MemberVerificationService.VerificationCrossChurchException.class,
        MemberProfileService.CrossChurchException.class
    })
    public ResponseEntity<Map<String, Object>> handleCrossChurch(
            RuntimeException ex, HttpServletRequest request) {
        return contractError(HttpStatus.FORBIDDEN, "CROSS_CHURCH_DENIED", ex.getMessage(),
                request, Map.of());
    }

    @ExceptionHandler(MemberVerificationService.VerificationGatedException.class)
    public ResponseEntity<Map<String, Object>> handleGated(
            MemberVerificationService.VerificationGatedException ex,
            HttpServletRequest request) {
        return contractError(HttpStatus.FORBIDDEN, "STATUS_GATED", ex.getMessage(), request,
                Map.of("currentStatus", ex.getCurrentStatus(),
                        "requestedStatus", ex.getRequestedStatus()));
    }

    @ExceptionHandler(MemberVerificationService.VerificationTransitionException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidTransition(
            MemberVerificationService.VerificationTransitionException ex,
            HttpServletRequest request) {
        return contractError(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_TRANSITION",
                ex.getMessage(), request, Map.of("currentStatus", ex.getCurrentStatus(),
                        "requestedStatus", ex.getRequestedStatus()));
    }

    @ExceptionHandler(MemberVerificationService.VerificationValidationException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(
            MemberVerificationService.VerificationValidationException ex,
            HttpServletRequest request) {
        return contractError(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                "Verification input validation failed", request,
                Map.of("fields", ex.getFields()));
    }

    @ExceptionHandler(MemberVerificationService.VerificationSubjectNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleSubjectNotFound(
            MemberVerificationService.VerificationSubjectNotFoundException ex,
            HttpServletRequest request) {
        log.warn("Verification subject not found for memberId={}", ex.getMemberId());
        return contractError(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                "Verification input validation failed", request,
                Map.of("fields", Map.of("memberId", "memberId is invalid")));
    }

    @ExceptionHandler(MemberProfileService.ProfileValidationException.class)
    public ResponseEntity<Map<String, Object>> handleProfileValidation(
            MemberProfileService.ProfileValidationException ex, HttpServletRequest request) {
        return contractError(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                "Verification resubmit validation failed", request,
                Map.of("fields", ex.getFields()));
    }

    @ExceptionHandler(MemberProfileService.ContactConflictException.class)
    public ResponseEntity<Map<String, Object>> handleContactConflict(
            MemberProfileService.ContactConflictException ex, HttpServletRequest request) {
        return contractError(HttpStatus.CONFLICT, ex.getCode(), ex.getMessage(), request,
                Map.of("conflictingField", ex.getConflictingField()));
    }

    @ExceptionHandler(MemberProfileService.ProfileLockedException.class)
    public ResponseEntity<Map<String, Object>> handleProfileLocked(
            MemberProfileService.ProfileLockedException ex, HttpServletRequest request) {
        return contractError(HttpStatus.FORBIDDEN, "STATUS_LOCKED", ex.getMessage(), request,
                Map.of("status", ex.getStatus()));
    }

    /**
     * ASD-STE100 F2: a concurrent stale-version decision passes the read-time
     * guard, then loses the JPA {@code @Version} race on
     * {@code member_verification_status} at flush time. Spring translates the
     * row-count mismatch to an {@link OptimisticLockingFailureException} (raw
     * JPA: {@link OptimisticLockException}); an empty re-read surfaces as
     * {@link EmptyResultDataAccessException}. All three previously fell
     * through to 500 with persistence detail in the response body. They now
     * fail as 409 {@code VERSION_CONFLICT} with the fixed decision vocabulary
     * (same code/status/message shape as the guard-driven conflict); the raw
     * persistence text stays in the server log only.
     */
    @ExceptionHandler({
        OptimisticLockException.class,
        OptimisticLockingFailureException.class,
        EmptyResultDataAccessException.class
    })
    public ResponseEntity<Map<String, Object>> handleStaleVersionWrite(
            RuntimeException ex, HttpServletRequest request) {
        log.warn("Verification stale-version write denied: {}", ex.toString());
        ResponseEntity<Map<String, Object>> response =
                MemberVerificationVersionConflictWriter.staleVersionConflict(request);
        log.warn("Verification {} {} -> {} {}", request.getMethod(), request.getRequestURI(),
                HttpStatus.CONFLICT.value(), MemberVerificationVersionConflictWriter.CODE);
        return response;
    }

    private ResponseEntity<Map<String, Object>> contractError(HttpStatus status, String code,
            String message, HttpServletRequest request, Map<String, Object> extras) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", status.value());
        body.put("error", code);
        body.put("message", message == null || message.isBlank() ? code : message);
        body.put("requestId", UUID.randomUUID().toString());
        if (extras != null) {
            body.putAll(extras);
        }
        log.warn("Verification {} {} -> {} {}", request.getMethod(), request.getRequestURI(),
                status.value(), code);
        return ResponseEntity.status(status).body(body);
    }
}
