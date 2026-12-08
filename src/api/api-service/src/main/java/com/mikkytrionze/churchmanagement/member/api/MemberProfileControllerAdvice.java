package com.mikkytrionze.churchmanagement.member.api;

import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.util.Map;
import java.util.UUID;

/**
 * T044 (019-member-mobile-onboarding): scoped contract-envelope advice for the
 * P1–P4 profile surface only.
 *
 * <p>{@code assignableTypes} keeps this mapping off every other controller:
 * the shared {@code GlobalExceptionHandler} behavior is unchanged. Every body
 * is {@code status}/{@code error}/{@code message}/{@code requestId}, plus
 * {@code fields} on validation failures and {@code conflictingField} on
 * conflicts, exactly as {@code contracts/profile-contract.md} section 2.x
 * requires. The T042 service javadoc pins the exception-to-envelope mapping
 * this advice implements:
 *
 * <ul>
 *   <li>{@code UnauthenticatedException} to {@code 401 UNAUTHENTICATED}.</li>
 *   <li>{@code ProfileLockedException} to {@code 403 STATUS_LOCKED}; the
 *   message always names the locking status ({@code pending_verification}).</li>
 *   <li>{@code CrossChurchException} to {@code 403 CROSS_CHURCH_DENIED}.</li>
 *   <li>{@code ContactConflictException} to {@code 409} with {@code error}
 *   {@code PHONE_CONFLICT}/{@code EMAIL_CONFLICT}/{@code IDEMPOTENCY_CONFLICT}
 *   and the matching {@code conflictingField}.</li>
 *   <li>{@code ProfileValidationException} to {@code 422 VALIDATION_FAILED}
 *   with {@code fields}.</li>
 *   <li>{@code PhotoUploadException} to its exact contract status/code
 *   ({@code 401}/{@code 403}/{@code 413}/{@code 415}/{@code 422}).</li>
 * </ul>
 */
@Slf4j
@RestControllerAdvice(assignableTypes = MemberProfileController.class)
public class MemberProfileControllerAdvice {

    @ExceptionHandler(MemberProfileService.UnauthenticatedException.class)
    public ResponseEntity<Map<String, Object>> handleUnauthenticated(
            MemberProfileService.UnauthenticatedException ex, HttpServletRequest request) {
        return envelope(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Authentication required",
                null, null, request);
    }

    @ExceptionHandler(MemberProfileService.ProfileLockedException.class)
    public ResponseEntity<Map<String, Object>> handleLocked(
            MemberProfileService.ProfileLockedException ex, HttpServletRequest request) {
        return envelope(HttpStatus.FORBIDDEN, "STATUS_LOCKED", ex.getMessage(), null, null,
                request);
    }

    @ExceptionHandler(MemberProfileService.CrossChurchException.class)
    public ResponseEntity<Map<String, Object>> handleCrossChurch(
            MemberProfileService.CrossChurchException ex, HttpServletRequest request) {
        return envelope(HttpStatus.FORBIDDEN, "CROSS_CHURCH_DENIED", ex.getMessage(), null,
                null, request);
    }

    @ExceptionHandler(MemberProfileService.ContactConflictException.class)
    public ResponseEntity<Map<String, Object>> handleConflict(
            MemberProfileService.ContactConflictException ex, HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, ex.getCode(), ex.getMessage(), null,
                ex.getConflictingField(), request);
    }

    @ExceptionHandler(MemberProfileService.ProfileValidationException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(
            MemberProfileService.ProfileValidationException ex, HttpServletRequest request) {
        return envelope(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                "Profile validation failed.", ex.getFields(), null, request);
    }

    @ExceptionHandler(MemberMediaService.PhotoUploadException.class)
    public ResponseEntity<Map<String, Object>> handlePhotoUpload(
            MemberMediaService.PhotoUploadException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.resolve(ex.getHttpStatus());
        if (status == null) {
            status = HttpStatus.UNPROCESSABLE_ENTITY;
        }
        return envelope(status, ex.getCode(), ex.getMessage(), ex.getFields(), null, request);
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<Map<String, Object>> handleMissingPart(
            MissingServletRequestPartException ex, HttpServletRequest request) {
        return envelope(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                "Photo file is required.",
                Map.of(ex.getRequestPartName(), ex.getRequestPartName() + " is required"),
                null, request);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Map<String, Object>> handleMissingParameter(
            MissingServletRequestParameterException ex, HttpServletRequest request) {
        return envelope(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                "Profile validation failed.",
                Map.of(ex.getParameterName(), ex.getParameterName() + " is required"), null,
                request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleUnreadable(
            HttpMessageNotReadableException ex, HttpServletRequest request) {
        return envelope(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                "Request body must be valid JSON.",
                Map.of("body", "request body must be valid JSON"), null, request);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> handleMaxUploadSize(
            MaxUploadSizeExceededException ex, HttpServletRequest request) {
        return envelope(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE",
                "File exceeds the 5 MB limit.", null, null, request);
    }

    private ResponseEntity<Map<String, Object>> envelope(HttpStatus status, String error,
            String message, Map<String, String> fields, String conflictingField,
            HttpServletRequest request) {
        log.warn("Profile request rejected: status={} error={} path={}", status.value(), error,
                request.getRequestURI());
        String requestId = request.getHeader("X-Correlation-ID");
        if (requestId == null || requestId.isBlank()) {
            requestId = MDC.get("correlationId");
        }
        if (requestId == null || requestId.isBlank()) {
            requestId = UUID.randomUUID().toString();
        }
        return ResponseEntity.status(status).body(MemberProfileErrorEnvelope.body(
                status.value(), error, message, requestId, fields, conflictingField));
    }
}
