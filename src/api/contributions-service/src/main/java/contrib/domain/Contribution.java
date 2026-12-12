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
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Objects;

// One member gift to one category in one church.
@Entity
@Table(name = "contribution",
    uniqueConstraints = @UniqueConstraint(name = "uk_contrib_church_key",
        columnNames = {"church_id", "idempotency_key"}),
    indexes = {
      @Index(name = "idx_contrib_church", columnList = "church_id"),
      @Index(name = "idx_contrib_category", columnList = "category_id"),
      @Index(name = "idx_contrib_status", columnList = "status")})
public class Contribution {

  // Allowed settlement currencies. It must match the category currency.
  public enum Currency {NGN, USD}

  // Lifecycle states. Webhooks apply forward transitions only.
  public enum Status {PENDING, SETTLED, REVERSED, FAILED}

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "church_id", nullable = false)
  private Long churchId;

  @Column(name = "category_id", nullable = false)
  private Long categoryId;

  @Column(name = "member_id", nullable = false)
  private Long memberId;

  @Column(name = "amount_minor", nullable = false)
  private Long amountMinor;

  @Enumerated(EnumType.STRING)
  @Column(name = "currency", nullable = false)
  private Currency currency;

  @Column(name = "idempotency_key", nullable = false, length = 128)
  private String idempotencyKey;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false)
  private Status status;

  @Column(name = "gateway_reference")
  private String gatewayReference;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  // JPA only. Application code uses the full constructor.
  protected Contribution() {
  }

  // Build one pending gift. The caller checks church sameness first.
  public Contribution(Long churchId, Long categoryId, Long memberId, long amountMinor,
      Currency currency, String idempotencyKey, String gatewayReference) {
    this.churchId = Objects.requireNonNull(churchId, "churchId");
    this.categoryId = Objects.requireNonNull(categoryId, "categoryId");
    this.memberId = Objects.requireNonNull(memberId, "memberId");
    this.currency = Objects.requireNonNull(currency, "currency");
    setAmount(amountMinor);
    setIdempotencyKey(idempotencyKey);
    this.status = Status.PENDING;
    this.gatewayReference = gatewayReference;
    Instant now = Instant.now();
    this.createdAt = now;
    this.updatedAt = now;
  }

  // Sets a positive minor-unit amount.
  private void setAmount(long amountMinor) {
    if (amountMinor <= 0) {
      throw new IllegalArgumentException("amountMinor is a positive integer");
    }
    this.amountMinor = amountMinor;
  }

  // Sets the per-church submission key. The key holds 1 to 128 characters.
  private void setIdempotencyKey(String key) {
    Objects.requireNonNull(key, "idempotencyKey");
    if (key.length() < 1 || key.length() > 128) {
      throw new IllegalArgumentException("idempotencyKey holds 1 to 128 characters");
    }
    this.idempotencyKey = key;
  }

  // Sets timestamps on insert when the constructor did not set them.
  @PrePersist
  void onCreate() {
    Instant now = Instant.now();
    if (createdAt == null) {
      createdAt = now;
    }
    if (updatedAt == null) {
      updatedAt = now;
    }
    if (status == null) {
      status = Status.PENDING;
    }
  }

  // Refreshes the change time on update.
  @PreUpdate
  void onUpdate() {
    updatedAt = Instant.now();
  }

  // Reports true when the move follows the forward-only lifecycle.
  public boolean canTransitionTo(Status next) {
    Objects.requireNonNull(next, "next");
    if (status == Status.PENDING) {
      return next == Status.SETTLED || next == Status.FAILED;
    }
    if (status == Status.SETTLED) {
      return next == Status.REVERSED;
    }
    return false;
  }

  // Moves the status forward. Pending settles or fails. Settled reverses only.
  public void transitionTo(Status next) {
    if (!canTransitionTo(next)) {
      throw new IllegalStateException("status moves forward only");
    }
    this.status = next;
    this.updatedAt = Instant.now();
  }

  public Long getId() {return id;}
  public Long getChurchId() {return churchId;}
  public Long getCategoryId() {return categoryId;}
  public Long getMemberId() {return memberId;}
  public Long getAmountMinor() {return amountMinor;}
  public Currency getCurrency() {return currency;}
  public String getIdempotencyKey() {return idempotencyKey;}
  public Status getStatus() {return status;}
  public String getGatewayReference() {return gatewayReference;}
  public Instant getCreatedAt() {return createdAt;}
  public Instant getUpdatedAt() {return updatedAt;}
}
