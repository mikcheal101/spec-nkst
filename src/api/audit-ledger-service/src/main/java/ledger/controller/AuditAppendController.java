package ledger.controller;

import tools.jackson.databind.JsonNode;
import java.util.Map;
import ledger.config.ErrorHandler;
import ledger.service.AuditReadService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Thin internal facade for append-only audit events.
 *
 * <p>It maps HTTP to service calls only. It owns no business
 * rules. It exposes read only. The sole write path lives in
 * IngestController. It exposes no update
 * path and no delete path in version 1.</p>
 */
@RestController
public class AuditAppendController {

  private final AuditReadService readService;

  /**
   * Wires the scoped read path.
   *
   * @param readService the scoped read path with redacted output
   */
  public AuditAppendController(AuditReadService readService) {
    this.readService = readService;
  }

  /**
   * Reads one audit event inside caller scope.
   *
   * @param eventId the event identifier from the path
   * @param caller the verified caller from mutual TLS
   * @return 200 with the redacted event
   */
  @GetMapping("/internal/audit-events/{eventId}")
  public ResponseEntity<JsonNode> readOne(@PathVariable String eventId, Authentication caller) {
    String subject = requireSubject(caller);
    if (eventId == null || eventId.isBlank()) {
      throw new ErrorHandler.ValidationFailedException("eventId");
    }
    return ResponseEntity.ok(readService.readById(eventId.trim(), subject));
  }

  /**
   * Lists audit events inside caller scope in ledger order.
   *
   * @param filters the query filters for the service to apply
   * @param caller the verified caller from mutual TLS
   * @return 200 with the scoped page and the exact total
   */
  @GetMapping("/internal/audit-events")
  public ResponseEntity<JsonNode> list(
      @RequestParam Map<String, String> filters, Authentication caller) {
    String subject = requireSubject(caller);
    return ResponseEntity.ok(readService.list(filters, subject));
  }

  /**
   * Resolves the caller subject or denies with no identity.
   *
   * @param caller the verified caller, may be null
   * @return the authenticated subject name
   */
  private String requireSubject(Authentication caller) {
    if (caller == null || !caller.isAuthenticated() || caller.getName() == null
        || caller.getName().isBlank()) {
      throw new ErrorHandler.NoIdentityException();
    }
    return caller.getName().trim();
  }

  /**
   * Maps an unknown in-scope identifier to 404 with a fixed body.
   *
   * @param ex the unknown identifier failure
   * @return 404 with a fixed code and no event data
   */
  @ExceptionHandler(ledger.service.AuditReadService.EventNotFoundException.class)
  public ResponseEntity<ErrorHandler.ErrorResponse> handleNotFound(
      ledger.service.AuditReadService.EventNotFoundException ex,
      jakarta.servlet.http.HttpServletRequest request) {
    String correlation = request.getHeader("X-Correlation-Id");
    if (correlation == null || correlation.isBlank()) {
      correlation = java.util.UUID.randomUUID().toString();
    }
    return ResponseEntity.status(404).body(new ErrorHandler.ErrorResponse("NOT_FOUND",
        "Audit Event is unknown in scope.", correlation));
  }
}
