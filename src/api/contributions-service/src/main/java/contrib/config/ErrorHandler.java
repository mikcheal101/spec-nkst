package contrib.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ErrorHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ErrorHandler.class);
    private static final String CORRELATION_HEADER = "X-Correlation-Id";

    public record ErrorResponse(String code, String message, String correlationId) {
    }

    public static class ValidationFailedException extends RuntimeException {
        private final String fieldName;
        public ValidationFailedException(String fieldName) {
            super("validation failed");
            this.fieldName = fieldName;
        }
        public String fieldName() {
            return fieldName;
        }
    }

    public static class NoIdentityException extends RuntimeException {
        public NoIdentityException() { super("no identity"); }
    }

    public static class ForbiddenException extends RuntimeException {
        public ForbiddenException() { super("forbidden"); }
    }
    public static class ScopeDeniedException extends RuntimeException {
        public ScopeDeniedException() { super("scope denied"); }
    }
    public static class KeyConflictException extends RuntimeException {
        public KeyConflictException() { super("key conflict"); }
    }

    public static class ReferenceConflictException extends RuntimeException {
        public ReferenceConflictException() { super("reference conflict"); }
    }

    public static class RateExceededException extends RuntimeException {
        public RateExceededException() { super("rate exceeded"); }
    }

    public static class RetryableFaultException extends RuntimeException {
        public RetryableFaultException() { super("retryable fault"); }
    }

    @ExceptionHandler(ValidationFailedException.class)
    public ResponseEntity<ErrorResponse> handleValidationFailed(ValidationFailedException ex, HttpServletRequest req) {
        String correlationId = resolveCorrelation(req);
        LOG.warn("code=VALIDATION_FAILED correlation={} field={}", correlationId, ex.fieldName());
        return reply(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", correlationId);
    }

    @ExceptionHandler(CurrencyUnsupportedException.class)
    public ResponseEntity<ErrorResponse> handleCurrencyUnsupported(CurrencyUnsupportedException ex, HttpServletRequest req) {
        String correlationId = resolveCorrelation(req);
        LOG.warn("code=CURRENCY_UNSUPPORTED correlation={} currency={}", correlationId, ex.currency());
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(new ErrorResponse(
            "CURRENCY_UNSUPPORTED", CurrencyUnsupportedException.SAFE_MESSAGE, correlationId));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleBeanValidation(MethodArgumentNotValidException ex, HttpServletRequest req) {
        String correlationId = resolveCorrelation(req);
        String field = ex.getBindingResult().getFieldErrors().stream().map(fe -> fe.getField()).sorted().findFirst().orElse("unknown");
        LOG.warn("code=VALIDATION_FAILED correlation={} field={}", correlationId, field);
        return reply(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", correlationId);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraint(ConstraintViolationException ex, HttpServletRequest req) {
        String correlationId = resolveCorrelation(req);
        LOG.warn("code=VALIDATION_FAILED correlation={} violations={}", correlationId, ex.getConstraintViolations().size());
        return reply(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", correlationId);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadable(HttpMessageNotReadableException ex, HttpServletRequest req) {
        String correlationId = resolveCorrelation(req);
        LOG.warn("code=VALIDATION_FAILED correlation={} field=body", correlationId);
        return reply(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", correlationId);
    }

    @ExceptionHandler(NoIdentityException.class)
    public ResponseEntity<ErrorResponse> handleNoIdentity(NoIdentityException ex, HttpServletRequest req) {
        String correlationId = resolveCorrelation(req);
        LOG.warn("code=NO_IDENTITY correlation={}", correlationId);
        return reply(HttpStatus.UNAUTHORIZED, "NO_IDENTITY", correlationId);
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ErrorResponse> handleForbidden(ForbiddenException ex, HttpServletRequest req) {
        String correlationId = resolveCorrelation(req);
        LOG.warn("code=FORBIDDEN correlation={}", correlationId);
        return reply(HttpStatus.FORBIDDEN, "FORBIDDEN", correlationId);
    }

    @ExceptionHandler(ScopeDeniedException.class)
    public ResponseEntity<ErrorResponse> handleScopeDenied(ScopeDeniedException ex, HttpServletRequest req) {
        String correlationId = resolveCorrelation(req);
        LOG.warn("code=SCOPE_DENIED correlation={}", correlationId);
        return reply(HttpStatus.FORBIDDEN, "SCOPE_DENIED", correlationId);
    }

    @ExceptionHandler(KeyConflictException.class)
    public ResponseEntity<ErrorResponse> handleKeyConflict(KeyConflictException ex, HttpServletRequest req) {
        String correlationId = resolveCorrelation(req);
        LOG.warn("code=KEY_CONFLICT correlation={}", correlationId);
        return reply(HttpStatus.CONFLICT, "KEY_CONFLICT", correlationId);
    }

    @ExceptionHandler(ReferenceConflictException.class)
    public ResponseEntity<ErrorResponse> handleReferenceConflict(ReferenceConflictException ex, HttpServletRequest req) {
        String correlationId = resolveCorrelation(req);
        LOG.warn("code=REFERENCE_CONFLICT correlation={}", correlationId);
        return reply(HttpStatus.CONFLICT, "REFERENCE_CONFLICT", correlationId);
    }

    @ExceptionHandler(RateExceededException.class)
    public ResponseEntity<ErrorResponse> handleRateExceeded(RateExceededException ex, HttpServletRequest req) {
        String correlationId = resolveCorrelation(req);
        LOG.warn("code=RATE_EXCEEDED correlation={}", correlationId);
        return reply(HttpStatus.TOO_MANY_REQUESTS, "RATE_EXCEEDED", correlationId);
    }

    @ExceptionHandler(RetryableFaultException.class)
    public ResponseEntity<ErrorResponse> handleRetryable(RetryableFaultException ex, HttpServletRequest req) {
        String correlationId = resolveCorrelation(req);
        LOG.warn("code=RETRYABLE_FAULT correlation={}", correlationId);
        return reply(HttpStatus.SERVICE_UNAVAILABLE, "RETRYABLE_FAULT", correlationId);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorHandler.ErrorResponse> handleUnknown(Exception ex, HttpServletRequest req) {
        String correlationId = resolveCorrelation(req);
        if (ex instanceof org.springframework.web.ErrorResponse framework) {
            HttpStatus status = HttpStatus.resolve(framework.getStatusCode().value());
            HttpStatus resolved = status != null ? status : HttpStatus.INTERNAL_SERVER_ERROR;
            String code = resolved.name();
            LOG.warn("code={} correlation={} type={}", code, correlationId, ex.getClass().getSimpleName());
            return ResponseEntity.status(framework.getStatusCode())
                    .body(new ErrorResponse(code, messageFor(code), correlationId));
        }
        LOG.warn("code=INTERNAL_FAULT correlation={} type={}", correlationId, ex.getClass().getSimpleName());
        return reply(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_FAULT", correlationId);
    }

    private ResponseEntity<ErrorResponse> reply(HttpStatus status, String code, String correlationId) {
        return ResponseEntity.status(status).body(new ErrorResponse(code, messageFor(code), correlationId));
    }

    private String resolveCorrelation(HttpServletRequest request) {
        String header = request != null ? request.getHeader(CORRELATION_HEADER) : null;
        if (header != null && !header.isBlank()) {
            String safe = ExceptionScrubber.safeCorrelationId(header);
            if (!"unknown".equals(safe)) {
                return safe;
            }
        }
        String mdc = MDC.get("correlationId");
        if (mdc != null && !mdc.isBlank()) {
            String safeMdc = ExceptionScrubber.safeCorrelationId(mdc);
            if (!"unknown".equals(safeMdc)) {
                return safeMdc;
            }
        }
        return UUID.randomUUID().toString();
    }

    private String messageFor(String code) {
        return switch (code) {
            case "VALIDATION_FAILED" -> "Request validation failed.";
            case "NO_IDENTITY" -> "Caller identity is missing.";
            case "FORBIDDEN" -> "Caller lacks permission.";
            case "SCOPE_DENIED" -> "Caller scope does not grant access.";
            case "KEY_CONFLICT" -> "Idempotency key already exists.";
            case "REFERENCE_CONFLICT" -> "Webhook event already processed.";
            case "RATE_EXCEEDED" -> "Request rate limit exceeded.";
            case "INTERNAL_FAULT" -> "Internal fault occurred.";
            case "METHOD_NOT_ALLOWED" -> "Method not allowed.";
            default -> "Transient fault. Retry the request.";
        };
    }
}
