package ledger.service;

import java.util.Objects;
import java.util.Optional;
import ledger.config.ErrorHandler;
import ledger.domain.AuditEvent;
import ledger.repository.AuditEventRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

// Guards the global idempotency key space for the audit ledger.
// One key maps to one Audit Event across the full ledger.
// A duplicate key returns the stored record with zero change.
@Service
public final class IdempotencyService {

  private final AuditEventRepository events;

  // Outcome of one key lookup. Duplicate is true on retry.
  public record LookupResult(AuditEvent event, boolean duplicate) {
  }

  public IdempotencyService(AuditEventRepository events) {
    this.events = Objects.requireNonNull(events, "events");
  }

  // Normalizes one raw key. It trims and rejects blank keys.
  public String normalize(String rawKey) {
    if (rawKey == null || rawKey.trim().isEmpty()) {
      throw new ErrorHandler.ValidationFailedException("Idempotency-Key");
    }
    return rawKey.trim();
  }

  // Finds the stored record for one key. It changes nothing.
  public synchronized Optional<AuditEvent> findExisting(String rawKey) {
    String key = normalize(rawKey);
    return events.findByIdempotencyKey(key);
  }

  // Checks one key for duplicate use. True means retry.
  public synchronized boolean isDuplicate(String rawKey) {
    return findExisting(rawKey).isPresent();
  }

  // Looks up one key. It returns the stored record on retry.
  // Callers append only when duplicate is false.
  public synchronized LookupResult lookup(String rawKey) {
    Optional<AuditEvent> stored = findExisting(rawKey);
    if (stored.isPresent()) {
      return new LookupResult(stored.get(), true);
    }
    return new LookupResult(null, false);
  }

  // Rejects one used key with a conflict. It changes nothing.
  public synchronized void requireAbsent(String rawKey) {
    if (findExisting(rawKey).isPresent()) {
      throw new ErrorHandler.KeyConflictException();
    }
  }

  // Recovers one lost race. A unique violation means another
  // writer stored the key first. It returns the stored record.
  public synchronized AuditEvent resolveRace(String rawKey,
      DataIntegrityViolationException conflict) {
    String key = normalize(rawKey);
    return events.findByIdempotencyKey(key).orElseThrow(() -> conflict);
  }
}
