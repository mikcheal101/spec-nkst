package ledger.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

// One immutable ledger record. It permits create and read only.
@Entity
@Table(name = "audit_event", uniqueConstraints = {
    @UniqueConstraint(name = "uk_audit_event_id", columnNames = "event_id"),
    @UniqueConstraint(name = "uk_audit_idempotency_key", columnNames = "idempotency_key")})
public class AuditEvent {

  // Target of the audited action.
  public enum TargetType {CHURCH, MEMBER, CREDENTIAL, ROLE, PROFILE}

  // Functional area of the audited action.
  public enum Category {SECURITY, AUTH, CREDENTIAL, PROFILE, ROLE, DOMAIN}

  // Result of the audited action.
  public enum Outcome {SUCCESS, DENIED, FAILED}

  // Ledger order. It is the primary key.
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "ledger_sequence")
  private Long ledgerSequence;
  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(name = "event_id", nullable = false, unique = true)
  private UUID eventId;
  // Server time. It carries data only.
  @Column(name = "server_ts", nullable = false)
  private Instant serverTs;
  // Producer time. It carries data only.
  @Column(name = "occurred_at", nullable = false)
  private Instant occurredAt;
  @Column(name = "church_id", nullable = false)
  private Long churchId;
  @Column(name = "producer_name", nullable = false)
  private String producerName;
  @Column(name = "event_type", nullable = false)
  private String eventType;
  @Column(name = "actor_id", nullable = false)
  private String actorId;
  @Column(name = "actor_role")
  private String actorRole;
  @Column(name = "actor_scope")
  private String actorScope;
  @Enumerated(EnumType.STRING)
  @Column(name = "target_type")
  private TargetType targetType;
  @Column(name = "target_id")
  private String targetId;
  @Enumerated(EnumType.STRING)
  @Column(name = "category")
  private Category category;
  @Column(name = "action")
  private String action;
  @Column(name = "source_service", nullable = false)
  private String sourceService;
  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(name = "correlation_id")
  private UUID correlationId;
  @Enumerated(EnumType.STRING)
  @Column(name = "outcome")
  private Outcome outcome;
  @Column(name = "schema_version", nullable = false)
  private Integer schemaVersion;
  @Column(name = "idempotency_key", nullable = false, unique = true)
  private String idempotencyKey;
  // Redacted state before the action.
  @Column(name = "before_ctx", columnDefinition = "JSON")
  private String beforeJson;
  // Redacted state after the action.
  @Column(name = "after_ctx", columnDefinition = "JSON")
  private String afterJson;
  @Column(name = "prior_hash")
  private String priorHash;
  @Column(name = "event_hash")
  private String eventHash;

  // JPA needs a no-arg constructor. Application code uses the full one.
  protected AuditEvent() {
  }

  // Build one full record. The service sets hashes and times first.
  public AuditEvent(UUID eventId, Instant serverTs, Instant occurredAt, Long churchId,
      String producerName, String eventType, String actorId, String actorRole,
      String actorScope, TargetType targetType,
      String targetId, Category category, String action, String sourceService,
      UUID correlationId, Outcome outcome, Integer schemaVersion, String idempotencyKey,
      String beforeJson, String afterJson, String priorHash, String eventHash) {
    this.eventId = eventId;
    this.serverTs = serverTs;
    this.occurredAt = occurredAt;
    this.churchId = churchId;
    this.producerName = producerName;
    this.eventType = eventType;
    this.actorId = actorId;
    this.actorRole = actorRole;
    this.actorScope = actorScope;
    this.targetType = targetType;
    this.targetId = targetId;
    this.category = category;
    this.action = action;
    this.sourceService = sourceService;
    this.correlationId = correlationId;
    this.outcome = outcome;
    this.schemaVersion = schemaVersion;
    this.idempotencyKey = idempotencyKey;
    this.beforeJson = beforeJson;
    this.afterJson = afterJson;
    this.priorHash = priorHash;
    this.eventHash = eventHash;
  }

  public Long getLedgerSequence() {return ledgerSequence;}
  public UUID getEventId() {return eventId;}
  public Instant getServerTs() {return serverTs;}
  public Instant getOccurredAt() {return occurredAt;}
  public Long getChurchId() {return churchId;}
  public String getProducerName() {return producerName;}
  public String getEventType() {return eventType;}
  public String getActorId() {return actorId;}
  public String getActorRole() {return actorRole;}
  public String getActorScope() {return actorScope;}
  public TargetType getTargetType() {return targetType;}
  public String getTargetId() {return targetId;}
  public Category getCategory() {return category;}
  public String getAction() {return action;}
  public String getSourceService() {return sourceService;}
  public UUID getCorrelationId() {return correlationId;}
  public Outcome getOutcome() {return outcome;}
  public Integer getSchemaVersion() {return schemaVersion;}
  public String getIdempotencyKey() {return idempotencyKey;}
  public String getBeforeJson() {return beforeJson;}
  public String getAfterJson() {return afterJson;}
  public String getPriorHash() {return priorHash;}
  public String getEventHash() {return eventHash;}
}
