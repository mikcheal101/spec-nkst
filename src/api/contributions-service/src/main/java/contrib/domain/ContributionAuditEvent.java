package contrib.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import tools.jackson.databind.ObjectMapper;

// One immutable audit fact. It permits create and read only.
@Entity
@Table(name = "contribution_audit_event",
    indexes = {
      @Index(name = "idx_audit_church", columnList = "church_id"),
      @Index(name = "idx_audit_entity", columnList = "church_id, entity_type, entity_id"),
      @Index(name = "idx_audit_action", columnList = "church_id, action, occurred_at")})
public class ContributionAuditEvent {

  // Kind of the changed record.
  public enum EntityType {CATEGORY, CONTRIBUTION}

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "church_id", nullable = false, updatable = false)
  private Long churchId;

  @Column(name = "actor_id", nullable = false, updatable = false)
  private String actorId;

  @Column(name = "action", nullable = false, updatable = false, length = 128)
  private String action;

  @Enumerated(EnumType.STRING)
  @Column(name = "entity_type", nullable = false, updatable = false)
  private EntityType entityType;

  @Column(name = "entity_id", nullable = false, updatable = false)
  private Long entityId;

  @Column(name = "reason_code", nullable = false, updatable = false, length = 128)
  private String reasonCode;

  @Column(name = "occurred_at", nullable = false, updatable = false)
  private Instant occurredAt;

  // JPA only. Application code uses the full constructor.
  protected ContributionAuditEvent() {
  }

  // Build one audit fact. The record holds data fields only.
  public ContributionAuditEvent(Long churchId, String actorId, String action,
      EntityType entityType, Long entityId, String reasonCode, Instant occurredAt) {
    Objects.requireNonNull(churchId, "churchId");
    Objects.requireNonNull(actorId, "actorId");
    Objects.requireNonNull(entityType, "entityType");
    Objects.requireNonNull(entityId, "entityId");
    Objects.requireNonNull(occurredAt, "occurredAt");
    this.churchId = churchId;
    this.actorId = actorId;
    this.action = checkField(action, "action");
    this.entityType = entityType;
    this.entityId = entityId;
    this.reasonCode = checkField(reasonCode, "reasonCode");
    this.occurredAt = occurredAt;
  }

  // Codes hold 1 to 128 characters, matching the VARCHAR(128) columns.
  private static String checkField(String value, String field) {
    Objects.requireNonNull(value, field);
    if (value.isEmpty() || value.length() > 128) {
      throw new IllegalArgumentException(field + " holds 1 to 128 characters");
    }
    return value;
  }

  // Defaults event time for direct JPA use.
  @PrePersist
  void ensureDefaults() {
    if (occurredAt == null) {
      occurredAt = Instant.now();
    }
  }

  // Serializes one audit payload with the shared mapper. No manual building.
  public static String serializePayload(ObjectMapper mapper, Object payload)
      throws tools.jackson.core.JacksonException {
    Objects.requireNonNull(mapper, "mapper");
    Objects.requireNonNull(payload, "payload");
    return mapper.writeValueAsString(payload);
  }

  public Long getId() {return id;}
  public Long getChurchId() {return churchId;}
  public String getActorId() {return actorId;}
  public String getAction() {return action;}
  public EntityType getEntityType() {return entityType;}
  public Long getEntityId() {return entityId;}
  public String getReasonCode() {return reasonCode;}
  public Instant getOccurredAt() {return occurredAt;}
}
