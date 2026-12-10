package ledger.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

// Holds one undelivered audit event in MySQL table fallback_buffer.
// Kafka carries the replay signal only. It carries no event data.
@Entity
@Table(
    name = "fallback_buffer",
    uniqueConstraints = @UniqueConstraint(name = "uk_fallback_idempotency", columnNames = "idempotency_key"),
    indexes = {
      @Index(name = "idx_fallback_sequence", columnList = "ledger_intent_sequence"),
      @Index(name = "idx_fallback_retry", columnList = "next_retry_time"),
      @Index(name = "idx_fallback_correlation", columnList = "correlation_id")
    })
public class FallbackRecord {

  // Hard cap for delivery attempts before manual review.
  public static final int MAX_ATTEMPTS = 3;

  @Id
  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(name = "buffer_id", nullable = false, updatable = false)
  private UUID bufferId;

  @Column(name = "idempotency_key", nullable = false, updatable = false)
  private String idempotencyKey;

  // Redacted ledger intent JSON. Never holds a raw secret.
  @Column(name = "ledger_intent", nullable = false, columnDefinition = "JSON")
  private String ledgerIntent;

  @Column(name = "attempt_count", nullable = false)
  private int attemptCount;

  @Column(name = "next_retry_time")
  private Instant nextRetryTime;

  // Defines replay order. Replay reads ascending order.
  @Column(name = "ledger_intent_sequence", nullable = false, updatable = false)
  private long ledgerIntentSequence;

  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(name = "correlation_id", updatable = false)
  private UUID correlationId;

  // JPA only. Use the full constructor for new records.
  protected FallbackRecord() {
  }

  public FallbackRecord(
      UUID bufferId, String idempotencyKey, String ledgerIntent,
      long ledgerIntentSequence, UUID correlationId, Instant nextRetryTime) {
    this.bufferId = bufferId == null ? UUID.randomUUID() : bufferId;
    this.idempotencyKey = Objects.requireNonNull(idempotencyKey, "idempotencyKey");
    this.ledgerIntent = Objects.requireNonNull(ledgerIntent, "ledgerIntent");
    this.ledgerIntentSequence = ledgerIntentSequence;
    this.correlationId = correlationId;
    this.nextRetryTime = nextRetryTime;
    this.attemptCount = 0;
  }

  // Sets defaults for direct JPA use.
  @PrePersist
  void ensureDefaults() {
    if (bufferId == null) {
      bufferId = UUID.randomUUID();
    }
  }

  // Adds one attempt. Stays at cap. Returns true when applied.
  public boolean incrementAttempt() {
    return incrementAttempt(null);
  }

  // Adds one attempt and sets next retry time. Stays at cap.
  public boolean incrementAttempt(Instant nextRetry) {
    if (attemptCount >= MAX_ATTEMPTS) {
      return false;
    }
    attemptCount++;
    if (nextRetry != null) {
      nextRetryTime = nextRetry;
    }
    return true;
  }

  // Reports true when attempts hit the cap.
  public boolean isExhausted() {
    return attemptCount >= MAX_ATTEMPTS;
  }

  // Reports true when one more attempt is allowed.
  public boolean canRetry() {
    return !isExhausted();
  }

  public UUID getBufferId() {
    return bufferId;
  }

  public String getIdempotencyKey() {
    return idempotencyKey;
  }

  public String getLedgerIntent() {
    return ledgerIntent;
  }

  public int getAttemptCount() {
    return attemptCount;
  }

  public Instant getNextRetryTime() {
    return nextRetryTime;
  }

  public long getLedgerIntentSequence() {
    return ledgerIntentSequence;
  }

  public UUID getCorrelationId() {
    return correlationId;
  }
}
