package ledger.controller;

import tools.jackson.databind.JsonNode;
import ledger.config.ErrorHandler;
import ledger.service.AuditAppendService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sole external write path for the audit ledger.
 *
 * <p>It exposes POST /internal/audit-events only. It owns no business
 * rules. It delegates each call to AuditAppendService. Status codes
 * follow contracts/audit-api.openapi.yaml: 201 for a new record,
 * 200 for a duplicate key with zero change, 400 for a failed check,
 * 401 for a missing identity, 403 for a denied scope, 409 for a key
 * or event conflict, 429 for an exceeded rate, 503 for a retryable
 * fault. ErrorHandler maps each failure to its fixed code.</p>
 */
@RestController
public class IngestController {

  private final AuditAppendService appendService;

  /**
   * Wires the single ingest path to the append owner.
   *
   * @param appendService the single owner of all appends
   */
  public IngestController(AuditAppendService appendService) {
    this.appendService = appendService;
  }

  /**
   * Appends one audit event. A duplicate key returns the first record.
   *
   * @param idempotencyKey the global unique key from the header
   * @param body the raw ingest payload for the service to validate
   * @param caller the verified caller from mutual TLS
   * @return 201 with the new record or 200 with the first record
   */
  @PostMapping("/internal/audit-events")
  public ResponseEntity<JsonNode> ingest(
      @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
      @RequestBody JsonNode body,
      Authentication caller) {
    String subject = requireSubject(caller);
    if (isBlank(idempotencyKey)) {
      throw new ErrorHandler.ValidationFailedException("Idempotency-Key");
    }
    AuditAppendService.AppendOutcome outcome =
        appendService.append(body, idempotencyKey.trim(), subject);
    HttpStatus status = outcome.duplicate() ? HttpStatus.OK : HttpStatus.CREATED;
    return ResponseEntity.status(status).body(outcome.payload());
  }

  /**
   * Resolves the caller subject or denies with no identity.
   *
   * @param caller the verified caller, may be null
   * @return the authenticated subject name
   */
  private String requireSubject(Authentication caller) {
    if (caller == null || !caller.isAuthenticated() || isBlank(caller.getName())) {
      throw new ErrorHandler.NoIdentityException();
    }
    return caller.getName().trim();
  }

  /**
   * Checks for null, empty, or whitespace-only text.
   *
   * @param value the text to check, may be null
   * @return true when the text carries no visible character
   */
  private boolean isBlank(String value) {
    return value == null || value.trim().isEmpty();
  }
}
