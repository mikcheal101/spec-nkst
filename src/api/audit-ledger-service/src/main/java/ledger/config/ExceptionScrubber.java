package ledger.config;

import jakarta.validation.ConstraintViolationException;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;

/**
 * Scrubs exceptions before logging so no secret reaches a log line.
 *
 * <p>Every log line holds only the fixed error code, the safe field
 * name, and the safe correlation identifier. The scrubber never reads
 * the exception message. It never logs the stack trace.</p>
 */
public final class ExceptionScrubber {

    /** Marker stored and logged in place of each secret value. */
    public static final String REDACTED = "[REDACTED]";

    private static final int MAX_FIELD_LENGTH = 64;
    private static final int MAX_CORRELATION_LENGTH = 64;

    private static final Set<String> SENSITIVE_TOKENS = Set.of(
            "password", "passwd", "pwd", "secret", "token",
            "apikey", "api-key", "accesskey", "clientsecret",
            "credential", "privatekey", "refreshtoken", "authorization");

    private ExceptionScrubber() {
    }

    /**
     * Safe failure view. It holds code, field, and correlation only.
     *
     * @param code the fixed error code, never a raw message
     * @param field the safe field name or {@code unknown}
     * @param correlationId the safe correlation identifier
     */
    public record ScrubbedFailure(String code, String field, String correlationId) {
    }

    /**
     * Scrubs one failure into its safe code, field, and correlation.
     *
     * @param failure the failure to scrub, may be null
     * @param correlationId the correlation identifier, may be null
     * @return the safe failure view, never null
     */
    public static ScrubbedFailure scrub(Throwable failure, String correlationId) {
        return new ScrubbedFailure(codeFor(failure), fieldFor(failure), safeCorrelationId(correlationId));
    }

    /**
     * Scrubs one raw text line. Replaces each secret value with the marker.
     *
     * @param raw the raw line, may be null
     * @return the scrubbed line with zero raw secrets
     */
    public static String scrub(String raw) {
        if (raw == null) {
            return REDACTED;
        }
        String scrubbed = raw.replaceAll("(?i)(password|passwd|pwd|secret|token|apikey|api_key|access_token|refresh_token)\\s*=\\s*\\S+",
            "$1=" + REDACTED);
        for (String token : SENSITIVE_TOKENS) {
            if (scrubbed.toLowerCase(java.util.Locale.ROOT).contains(token)) {
                scrubbed = scrubbed + " " + REDACTED;
                break;
            }
        }
        return scrubbed;
    }

    /**
     * Logs one scrubbed failure with code, correlation, and field only.
     *
     * @param log the logger, ignored when null
     * @param failure the failure to scrub, may be null
     * @param correlationId the correlation identifier, may be null
     */
    public static void logWarn(Logger log, Throwable failure, String correlationId) {
        if (log == null) {
            return;
        }
        ScrubbedFailure scrubbed = scrub(failure, correlationId);
        log.warn("code={} correlation={} field={}", scrubbed.code(), scrubbed.correlationId(), scrubbed.field());
    }

    /**
     * Maps one failure to its fixed deterministic error code.
     *
     * @param failure the failure to map, may be null
     * @return the fixed error code, never null
     */
    public static String codeFor(Throwable failure) {
        if (failure instanceof ErrorHandler.ValidationFailedException
                || failure instanceof MethodArgumentNotValidException
                || failure instanceof ConstraintViolationException
                || failure instanceof HttpMessageNotReadableException) {
            return "VALIDATION_FAILED";
        }
        if (failure instanceof ErrorHandler.NoIdentityException) {
            return "NO_IDENTITY";
        }
        if (failure instanceof ErrorHandler.ForbiddenException) {
            return "FORBIDDEN";
        }
        if (failure instanceof ErrorHandler.ScopeDeniedException) {
            return "SCOPE_DENIED";
        }
        if (failure instanceof ErrorHandler.KeyConflictException) {
            return "KEY_CONFLICT";
        }
        if (failure instanceof ErrorHandler.EventIdConflictException) {
            return "EVENT_ID_CONFLICT";
        }
        if (failure instanceof ErrorHandler.RateExceededException) {
            return "RATE_EXCEEDED";
        }
        return "RETRYABLE_FAULT";
    }

    /**
     * Extracts one safe field name from a failure without its value.
     *
     * @param failure the failure to inspect, may be null
     * @return the safe field name, {@code body}, or {@code unknown}
     */
    public static String fieldFor(Throwable failure) {
        if (failure instanceof ErrorHandler.ValidationFailedException validation) {
            return safeFieldName(validation.fieldName());
        }
        if (failure instanceof MethodArgumentNotValidException bean) {
            String first = bean.getBindingResult().getFieldErrors().stream()
                    .map(fieldError -> fieldError.getField())
                    .sorted()
                    .findFirst()
                    .orElse("unknown");
            return safeFieldName(first);
        }
        if (failure instanceof HttpMessageNotReadableException) {
            return "body";
        }
        return "unknown";
    }

    /**
     * Keeps one field name only when it holds safe identifier characters.
     *
     * @param field the raw field name, may be null
     * @return the trimmed field name or {@code unknown}
     */
    public static String safeFieldName(String field) {
        if (field == null || field.isBlank()) {
            return "unknown";
        }
        String trimmed = field.trim();
        if (trimmed.length() > MAX_FIELD_LENGTH || !trimmed.matches("[A-Za-z0-9._-]+")) {
            return "unknown";
        }
        return trimmed;
    }

    /**
     * Keeps one correlation identifier only when it holds safe characters.
     *
     * @param correlationId the raw correlation identifier, may be null
     * @return the trimmed identifier or {@code unknown}
     */
    public static String safeCorrelationId(String correlationId) {
        if (correlationId == null || correlationId.isBlank()) {
            return "unknown";
        }
        String trimmed = correlationId.trim();
        if (trimmed.length() > MAX_CORRELATION_LENGTH || !trimmed.matches("[A-Za-z0-9-]+")) {
            return "unknown";
        }
        return trimmed;
    }

    /**
     * Checks whether a field name denotes a secret-bearing value.
     *
     * @param name the field name, may be null
     * @return true when the name matches a secret token
     */
    public static boolean isSensitiveName(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        for (String token : SENSITIVE_TOKENS) {
            if (lower.contains(token)) {
                return true;
            }
        }
        return false;
    }
}
