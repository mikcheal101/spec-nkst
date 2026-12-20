package contrib.config;

import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Fixed wire codes and messages for error replies.
 *
 * <p>A 409 keeps the precise conflict code when the service names one, so a
 * terminal conflict is never labelled as a transient fault. Every message is
 * constant and free of exception text.</p>
 */
public final class ErrorCatalog {

    private static final String DEFAULT_MESSAGE = "Transient fault. Retry the request.";

    private static final Set<String> PRECISE_CONFLICTS = Set.of(
            "CONTRIBUTION_FINAL", "CONTRIBUTION_NOT_SETTLED");

    private static final Map<String, String> MESSAGES = Map.ofEntries(
            Map.entry("VALIDATION_FAILED", "Request validation failed."),
            Map.entry("NO_IDENTITY", "Caller identity is missing."),
            Map.entry("FORBIDDEN", "Caller lacks permission."),
            Map.entry("SCOPE_DENIED", "Caller scope does not grant access."),
            Map.entry("KEY_CONFLICT", "Idempotency key already exists."),
            Map.entry("REFERENCE_CONFLICT",
                    "Idempotency key was already used with a different request payload."),
            Map.entry("CONTRIBUTION_FINAL",
                    "Contribution is already final; retrying will not change the outcome."),
            Map.entry("CONTRIBUTION_NOT_SETTLED",
                    "Contribution is not settled; no receipt is available."),
            Map.entry("RATE_EXCEEDED", "Request rate limit exceeded."),
            Map.entry("INTERNAL_FAULT", "Internal fault occurred."),
            Map.entry("METHOD_NOT_ALLOWED", "Method not allowed."),
            Map.entry("CONFLICT",
                    "Request conflicts with the current state; retrying unchanged will not help."));

    private ErrorCatalog() {
    }

    /** Keeps a precise 409 reason code; every other code is the status name. */
    public static String codeFor(HttpStatus status, Exception failure) {
        String reason = reasonOf(failure);
        return status == HttpStatus.CONFLICT && PRECISE_CONFLICTS.contains(reason)
                ? reason : status.name();
    }

    /** Fixed safe message for one wire code. */
    public static String messageFor(String code) {
        return MESSAGES.getOrDefault(code, DEFAULT_MESSAGE);
    }

    /** Reads only the service-authored reason, never the exception message. */
    private static String reasonOf(Exception failure) {
        if (!(failure instanceof ResponseStatusException status)) {
            return "";
        }
        String reason = status.getReason();
        return reason == null ? "" : reason.trim();
    }
}
