package contrib.config;

import jakarta.validation.ConstraintViolationException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;

/**
 * Scrubs failures before logging so no credential reaches a log line.
 *
 * <p>Every log line holds only the fixed error code, the safe field
 * name, and the safe correlation identifier. The scrubber never reads
 * the exception message. It never logs the stack trace.</p>
 */
public final class ExceptionScrubber {

    /** Marker stored and logged in place of each credential value. */
    public static final String REDACTED = "[REDACTED]";

    private static final int MAX_FIELD_LENGTH = 64;
    private static final int MAX_CORRELATION_LENGTH = 64;

    // Lower-cased name fragments that mark a field as credential-bearing.
    private static final List<String> SENSITIVE_NAME_PARTS = List.of(
            "password", "passwd", "pwd", "secret", "token",
            "apikey", "accesskey", "clientsecret",
            "privatekey", "refreshtoken", "sessiontoken",
            "idtoken", "authorization", "bearer", "credential");

    // Standalone credential shapes: key headers, key ids, tokens.
    private static final Pattern SECRET_VALUE_PATTERN = Pattern.compile(
            "-----BEGIN [A-Z ]*PRIVATE KEY-----|AKIA[0-9A-Z]{16}|eyJ[A-Za-z0-9_-]+\\.eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+|"
            + "(?i)(bearer [A-Za-z0-9\\-._~+/=]+|sk_(live|test)_[A-Za-z0-9]+|ghp_[A-Za-z0-9]+|gho_[A-Za-z0-9]+|xox[bap]-[A-Za-z0-9-]+)");

    private static final String SENSITIVE_NAMES =
            "password|passwd|pwd|secret|token|api[_-]?key|access[_-]?key|"
            + "client[_-]?secret|credential|private[_-]?key|refresh[_-]?token|session[_-]?token|id[_-]?token|authorization|bearer";

    // Named pairs with an equals or colon separator and optional quotes.
    private static final Pattern NAMED_SECRET_PATTERN = Pattern.compile("(?i)([\"']?)("
            + SENSITIVE_NAMES + ")([\"']?)(\\s*[=:]\\s*)([\"']?)[^\\s\"',}]+");

    // Bare pairs with no separator, such as "user secret hunter2".
    private static final Pattern BARE_SECRET_PATTERN = Pattern.compile("(?i)\\b("
            + SENSITIVE_NAMES + ")\\s+[^\\s=:,\"'{}]+");

    private ExceptionScrubber() {
    }

    /** Safe failure view: code, field, and correlation only. */
    public record ScrubbedFailure(String code, String field, String correlationId) {
    }

    /** Scrubs one failure into its safe code, field, and correlation. */
    public static ScrubbedFailure scrub(Throwable failure, String correlationId) {
        return new ScrubbedFailure(codeFor(failure), fieldFor(failure), safeCorrelationId(correlationId));
    }

    /** Scrubs one raw text line, replacing each credential value with the marker. */
    public static String scrub(String raw) {
        if (raw == null) {
            return REDACTED;
        }
        String scrubbed = SECRET_VALUE_PATTERN.matcher(raw).replaceAll(REDACTED);
        scrubbed = NAMED_SECRET_PATTERN.matcher(scrubbed).replaceAll("$1$2$3$4$5" + REDACTED);
        return BARE_SECRET_PATTERN.matcher(scrubbed).replaceAll("$1 " + REDACTED);
    }

    /** Logs one scrubbed failure with code, correlation, and field only. */
    public static void logWarn(Logger log, Throwable failure, String correlationId) {
        if (log == null) {
            return;
        }
        ScrubbedFailure scrubbed = scrub(failure, correlationId);
        log.warn("code={} correlation={} field={}", scrubbed.code(), scrubbed.correlationId(), scrubbed.field());
    }

    /** Maps one failure to its fixed deterministic error code. */
    public static String codeFor(Throwable failure) {
        if (isValidationFailure(failure)) {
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
        if (failure instanceof ErrorHandler.ReferenceConflictException) {
            return "REFERENCE_CONFLICT";
        }
        if (failure instanceof ErrorHandler.RateExceededException) {
            return "RATE_EXCEEDED";
        }
        return "RETRYABLE_FAULT";
    }

    private static boolean isValidationFailure(Throwable failure) {
        return failure instanceof ErrorHandler.ValidationFailedException
                || failure instanceof MethodArgumentNotValidException
                || failure instanceof ConstraintViolationException
                || failure instanceof HttpMessageNotReadableException;
    }

    /** Extracts one safe field name from a failure without its value. */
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

    /** Keeps one field name only when it holds safe identifier characters. */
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

    /** Keeps one correlation identifier only when it holds safe characters. */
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

    /** True when the field name denotes a credential-bearing value. */
    public static boolean isSensitiveName(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        String compact = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        for (String part : SENSITIVE_NAME_PARTS) {
            if (compact.contains(part)) {
                return true;
            }
        }
        return false;
    }
}
