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
import java.time.Instant;
import java.util.Objects;

// One collection target in one church. Deactivation stops submits only.
@Entity
@Table(name = "contribution_category", indexes = {
    @Index(name = "idx_category_church", columnList = "church_id"),
    @Index(name = "idx_category_church_active", columnList = "church_id,active")})
public class ContributionCategory {

  // Allowed collection target kinds. CUSTOM_OTHER stores "custom-other".
  public enum CategoryType {TITHE, OFFERING, CUSTOM_OTHER}

  // Allowed settlement currencies. No conversion happens between them.
  public enum Currency {NGN, USD, GBP}

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "church_id", nullable = false)
  private Long churchId;

  @Column(name = "name", nullable = false, length = 100)
  private String name;

  @Enumerated(EnumType.STRING)
  @Column(name = "type", nullable = false)
  private CategoryType type;

  @Enumerated(EnumType.STRING)
  @Column(name = "currency", nullable = false)
  private Currency currency;

  @Column(name = "active", nullable = false)
  private boolean active;

  @Column(name = "min_amount_minor")
  private Long minAmountMinor;

  @Column(name = "max_amount_minor")
  private Long maxAmountMinor;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  // JPA only. Application code uses the full constructor.
  protected ContributionCategory() {
  }

  // Build one full category. Active defaults to false when null.
  public ContributionCategory(Long churchId, String name, CategoryType type,
      Currency currency, Boolean active, Long minAmountMinor, Long maxAmountMinor) {
    this.churchId = Objects.requireNonNull(churchId, "churchId");
    this.type = Objects.requireNonNull(type, "type");
    this.currency = Objects.requireNonNull(currency, "currency");
    setName(name);
    this.active = active != null && active;
    setBounds(minAmountMinor, maxAmountMinor);
    Instant now = Instant.now();
    this.createdAt = now;
    this.updatedAt = now;
  }

  // Names the category. The name holds 1 to 100 characters.
  private void setName(String name) {
    Objects.requireNonNull(name, "name");
    if (name.length() < 1 || name.length() > 100) {
      throw new IllegalArgumentException("name holds 1 to 100 characters");
    }
    this.name = name;
  }

  // Sets optional bounds. Each bound stays non-negative. Min stays below max.
  private void setBounds(Long min, Long max) {
    if (min != null && min < 0) {
      throw new IllegalArgumentException("minAmountMinor stays non-negative");
    }
    if (max != null && max < 0) {
      throw new IllegalArgumentException("maxAmountMinor stays non-negative");
    }
    if (min != null && max != null && min > max) {
      throw new IllegalArgumentException("minAmountMinor stays below maxAmountMinor");
    }
    this.minAmountMinor = min;
    this.maxAmountMinor = max;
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
  }

  // Refreshes the change time on update.
  @PreUpdate
  void onUpdate() {
    updatedAt = Instant.now();
  }

  // Reports true when members may submit: active and on the NGN-only runtime policy.
  public boolean isSubmittable() {
    return active && currency != null && CurrencyCodes.isAccepted(currency.name());
  }

  // Applies an admin edit to the managed row so save merges the same row.
  public void updateDetails(String name, CategoryType type, Currency currency, boolean active,
      Long minAmountMinor, Long maxAmountMinor) {
    setName(Objects.requireNonNull(name, "name"));
    this.type = Objects.requireNonNull(type, "type");
    this.currency = Objects.requireNonNull(currency, "currency");
    setBounds(minAmountMinor, maxAmountMinor);
    this.active = active;
    this.updatedAt = Instant.now();
  }

  // Reports true when the amount fits the optional minimum and maximum.
  public boolean allowsAmount(long amountMinor) {
    if (minAmountMinor != null && amountMinor < minAmountMinor) {
      return false;
    }
    return maxAmountMinor == null || amountMinor <= maxAmountMinor;
  }

  public Long getId() {return id;}
  public Long getChurchId() {return churchId;}
  public String getName() {return name;}
  public CategoryType getType() {return type;}
  public Currency getCurrency() {return currency;}
  public boolean isActive() {return active;}
  public Long getMinAmountMinor() {return minAmountMinor;}
  public Long getMaxAmountMinor() {return maxAmountMinor;}
  public Instant getCreatedAt() {return createdAt;}
  public Instant getUpdatedAt() {return updatedAt;}
}
