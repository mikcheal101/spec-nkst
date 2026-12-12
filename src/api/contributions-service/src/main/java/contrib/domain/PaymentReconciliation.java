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
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Objects;
import java.util.regex.Pattern;

// Links one gateway payment to one contribution. Dedupe is per church:
// the same gateway pair may recur in another church, never in one church.
@Entity
@Table(name = "payment_reconciliation",
    uniqueConstraints = @UniqueConstraint(name = "uk_recon_church_webhook_dedupe",
        columnNames = {"church_id", "gateway_event_id", "gateway_reference"}),
    indexes = {
      @Index(name = "idx_recon_church", columnList = "church_id"),
      @Index(name = "idx_recon_contribution", columnList = "contribution_id"),
      @Index(name = "idx_recon_church_event", columnList = "church_id,gateway_event_id")})
public class PaymentReconciliation {

  // Result of matching gateway money to a contribution.
  public enum MatchResult {MATCHED, MISMATCHED, UNMATCHED}

  // Gateway reference charset: letters, digits, dot, hyphen, equals.
  private static final Pattern REFERENCE = Pattern.compile("[A-Za-z0-9.\\-=]{1,128}");

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "church_id", nullable = false, updatable = false)
  private Long churchId;

  @Column(name = "contribution_id", updatable = false)
  private Long contributionId;

  @Column(name = "gateway_reference", nullable = false, length = 128, updatable = false)
  private String gatewayReference;

  @Column(name = "gateway_event_id", nullable = false, updatable = false)
  private String gatewayEventId;

  @Enumerated(EnumType.STRING)
  @Column(name = "match_result", nullable = false)
  private MatchResult matchResult;

  @Column(name = "account_expires_at")
  private Instant accountExpiresAt;

  @Column(name = "received_at", nullable = false, updatable = false)
  private Instant receivedAt;

  // Optimistic lock. Concurrent webhook deliveries collide here; callers
  // catch the lock exception and re-read before retrying. Backed by V2.
  @Version
  private Long version;

  @Column(name = "processed_at")
  private Instant processedAt;

  // JPA only. Application code uses the full constructor.
  protected PaymentReconciliation() {
  }

  // Build one reconciliation. Dedupe uses gateway event plus reference.
  public PaymentReconciliation(Long churchId, Long contributionId, String gatewayReference,
      String gatewayEventId, MatchResult matchResult, Instant accountExpiresAt,
      Instant receivedAt, Instant processedAt) {
    Objects.requireNonNull(churchId, "churchId");
    Objects.requireNonNull(gatewayReference, "gatewayReference");
    Objects.requireNonNull(gatewayEventId, "gatewayEventId");
    Objects.requireNonNull(matchResult, "matchResult");
    Objects.requireNonNull(receivedAt, "receivedAt");
    if (!REFERENCE.matcher(gatewayReference).matches()) {
      throw new IllegalArgumentException("gatewayReference invalid");
    }
    this.churchId = churchId;
    this.contributionId = contributionId;
    this.gatewayReference = gatewayReference;
    this.gatewayEventId = gatewayEventId;
    this.matchResult = matchResult;
    this.accountExpiresAt = accountExpiresAt;
    this.receivedAt = receivedAt;
    this.processedAt = processedAt;
  }

  // Defaults receipt time for direct JPA use.
  @PrePersist
  void ensureDefaults() {
    if (receivedAt == null) {
      receivedAt = Instant.now();
    }
  }

  public Long getId() {return id;}
  public Long getChurchId() {return churchId;}
  public Long getContributionId() {return contributionId;}
  public String getGatewayReference() {return gatewayReference;}
  public String getGatewayEventId() {return gatewayEventId;}
  public MatchResult getMatchResult() {return matchResult;}
  public Instant getAccountExpiresAt() {return accountExpiresAt;}
  public Instant getReceivedAt() {return receivedAt;}
  public Instant getProcessedAt() {return processedAt;}
  public Long getVersion() {return version;}
}
