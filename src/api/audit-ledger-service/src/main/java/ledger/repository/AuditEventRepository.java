package ledger.repository;

import java.util.Optional;
import java.util.UUID;
import ledger.domain.AuditEvent;
import org.springframework.data.repository.Repository;

/**
 * Insert-only store for immutable ledger records.
 * It permits save and read only. It permits no update and no delete.
 */
public interface AuditEventRepository extends Repository<AuditEvent, Long> {

  /**
   * Insert one ledger record.
   * @param entity the record to insert, never null
   * @param <entityType> the record type
   * @return the stored record
   */
  <entityType extends AuditEvent> entityType save(entityType entity);

  /**
   * Find one record by ledger sequence.
   * @param ledgerSequence the primary key, never null
   * @return the record when present
   */
  Optional<AuditEvent> findById(Long ledgerSequence);

  /**
   * Find one record by global event identifier.
   * @param eventId the event identifier, never null
   * @return the record when present
   */
  Optional<AuditEvent> findByEventId(UUID eventId);

  /**
   * Find one record by global idempotency key.
   * @param idempotencyKey the idempotency key, never null
   * @return the record when present
   */
  Optional<AuditEvent> findByIdempotencyKey(String idempotencyKey);

  /**
   * Find the head of the chain: the record with the highest ledger sequence.
   * The service loads the head hash and clock from this row at startup.
   * @return the latest record when the ledger is non-empty
   */
  Optional<AuditEvent> findTopByOrderByLedgerSequenceDesc();
}
