package contrib.config;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps a lost, non-reissuable virtual account to a precise 409.
 *
 * <p>Ordered before {@link ErrorHandler} so its generic exception branch does
 * not flatten this conflict into a transient-fault reply. The body carries
 * only the fixed code, the safe message, and the correlation identifier.</p>
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class VirtualAccountUnavailableHandler {

  public static final String CODE = "VIRTUAL_ACCOUNT_UNAVAILABLE";

  public static final String SAFE_MESSAGE =
      "Virtual account details are no longer available for this contribution.";

  private static final Logger LOG = LoggerFactory.getLogger(VirtualAccountUnavailableHandler.class);

  @ExceptionHandler(VirtualAccountUnavailableException.class)
  public ResponseEntity<ErrorHandler.ErrorResponse> handle(
      VirtualAccountUnavailableException ex, HttpServletRequest request) {
    String correlationId = ExceptionScrubber.safeCorrelationId(
        request.getHeader("X-Correlation-Id"));
    LOG.warn("code={} correlation={}", CODE, correlationId);
    return ResponseEntity.status(HttpStatus.CONFLICT)
        .body(new ErrorHandler.ErrorResponse(CODE, SAFE_MESSAGE, correlationId));
  }
}
