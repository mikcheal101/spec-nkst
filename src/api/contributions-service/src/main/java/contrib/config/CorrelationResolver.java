package contrib.config;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.slf4j.MDC;

/**
 * One correlation id per request.
 *
 * <p>The sanitised inbound header wins, then a value already bound to the
 * request or the logging context, then a minted id. The result is stored on
 * the request so gateway, audit, outbox, mTLS, and error-body readers all see
 * the same value. Values are always passed through
 * {@link ExceptionScrubber#safeCorrelationId(String)}; correlation is never
 * derived from credentials.</p>
 */
public final class CorrelationResolver {

    public static final String HEADER = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";
    static final String ATTRIBUTE = CorrelationResolver.class.getName() + ".id";

    private CorrelationResolver() {
    }

    /** Resolves once per request and reuses the bound value afterwards. */
    public static String resolve(HttpServletRequest request) {
        if (request == null) {
            return resolve((String) null);
        }
        Object bound = request.getAttribute(ATTRIBUTE);
        if (bound instanceof String id && isSafe(id)) {
            return id;
        }
        String resolved = resolve(request.getHeader(HEADER));
        request.setAttribute(ATTRIBUTE, resolved);
        return resolved;
    }

    /** Resolves from a header value, then MDC, then a minted UUID. */
    public static String resolve(String header) {
        String fromHeader = usable(ExceptionScrubber.safeCorrelationId(header));
        if (fromHeader != null) {
            return fromHeader;
        }
        String fromMdc = usable(ExceptionScrubber.safeCorrelationId(MDC.get(MDC_KEY)));
        return fromMdc != null ? fromMdc : UUID.randomUUID().toString();
    }

    private static boolean isSafe(String id) {
        return usable(ExceptionScrubber.safeCorrelationId(id)) != null;
    }

    private static String usable(String safe) {
        return "unknown".equals(safe) ? null : safe;
    }
}
