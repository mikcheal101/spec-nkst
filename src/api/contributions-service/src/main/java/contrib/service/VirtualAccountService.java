package contrib.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Dedicated virtual-account issuance for bank-transfer giving (FR-008).
 *
 * <p>Requests one gateway virtual account per contribution. Supported
 * currencies are NGN and USD; GBP and crypto are rejected before any
 * gateway call. Each issuance records the gateway account with a 24-hour
 * expiry, and a replay of the same reference returns that account instead
 * of assigning a second one. The account is deactivated after settlement,
 * failure, or expiry so the gateway can recycle its account quota.
 */
@Service
public class VirtualAccountService {

  private static final Logger LOG = LoggerFactory.getLogger(VirtualAccountService.class);

  /** Virtual-account lifetime: 24 hours without payment, then failed. */
  public static final Duration ACCOUNT_TTL = Duration.ofHours(24);

  private static final Set<String> SUPPORTED_CURRENCIES = Set.of("NGN", "USD");

  /** Gateway port. The default deactivate is a no-op for test doubles. */
  @FunctionalInterface
  public interface Gateway {
    VirtualAccount request(Long churchId, Long contributionId, long amountMinor,
        String currency, String reference);

    default void deactivate(String reference) {
    }
  }

  /** Gateway-issued account details echoed back to the member. */
  public record VirtualAccount(
      String accountNumber,
      String bankName,
      long amountMinor,
      String currency,
      String reference,
      long contributionId) {
    public VirtualAccount {
      Objects.requireNonNull(accountNumber, "accountNumber");
      Objects.requireNonNull(bankName, "bankName");
      Objects.requireNonNull(currency, "currency");
      Objects.requireNonNull(reference, "reference");
    }
  }

  /** Local issuance record: the gateway account plus its 24-hour expiry. */
  public record Issuance(VirtualAccount account, Instant expiresAt) {
    public Issuance {
      Objects.requireNonNull(account, "account");
      Objects.requireNonNull(expiresAt, "expiresAt");
    }
  }

  private final Gateway gateway;
  private final ConcurrentMap<String, Issuance> issuances = new ConcurrentHashMap<>();

  public VirtualAccountService(Gateway gateway) {
    this.gateway = Objects.requireNonNull(gateway, "gateway");
  }

  /**
   * Issues one dedicated virtual account for one contribution.
   *
   * @param churchId owning church, never null
   * @param contributionId contribution the account is dedicated to, never null
   * @param amountMinor minor-unit amount, positive
   * @param currency NGN or USD, never null
   * @param reference gateway reference, never blank
   * @return gateway-issued account echoing number, bank, amount, and reference
   * @throws IllegalArgumentException for GBP, crypto, or any unsupported currency
   */
  public VirtualAccount issue(Long churchId, Long contributionId, long amountMinor,
      String currency, String reference) {
    Objects.requireNonNull(churchId, "churchId");
    Objects.requireNonNull(contributionId, "contributionId");
    Objects.requireNonNull(currency, "currency");
    Objects.requireNonNull(reference, "reference");
    if (amountMinor <= 0) {
      throw new IllegalArgumentException("amountMinor is a positive integer");
    }
    if (reference.isBlank()) {
      throw new IllegalArgumentException("reference is never blank");
    }
    if (!SUPPORTED_CURRENCIES.contains(currency)) {
      throw new IllegalArgumentException("currency is NGN or USD");
    }
    Issuance prior = issuances.get(reference);
    if (prior != null) {
      return prior.account();
    }
    VirtualAccount issued =
        gateway.request(churchId, contributionId, amountMinor, currency, reference);
    Objects.requireNonNull(issued, "issued");
    issuances.put(reference, new Issuance(issued, Instant.now().plus(ACCOUNT_TTL)));
    return issued;
  }

  /**
   * Deactivates the account so the gateway recycles its quota.
   * Called after settlement, failure, or 24-hour expiry.
   * Repeating it is safe: the gateway treats an unknown reference
   * as already deactivated and the local issuance is always dropped.
   *
   * @param reference gateway reference, never null
   */
  public void deactivate(String reference) {
    Objects.requireNonNull(reference, "reference");
    try {
      gateway.deactivate(reference);
    } finally {
      issuances.remove(reference);
    }
  }

  /**
   * Best-effort deactivation for settlement, failure, and expiry paths.
   * Blank or unknown references and gateway faults are absorbed, so the
   * caller's saved status never rolls back and repeats stay idempotent.
   *
   * @param reference gateway reference, may be null
   */
  public void release(String reference) {
    if (reference == null || reference.isBlank()) {
      return;
    }
    try {
      deactivate(reference);
    } catch (RuntimeException ex) {
      LOG.warn("code=VIRTUAL_ACCOUNT_DEACTIVATE_FAILED");
    }
  }

  /**
   * Reports the 24-hour expiry recorded at issuance.
   *
   * @param reference gateway reference, never null
   * @return the expiry, or empty when never issued or already deactivated
   */
  public Optional<Instant> accountExpiresAt(String reference) {
    Objects.requireNonNull(reference, "reference");
    Issuance issuance = issuances.get(reference);
    return issuance == null ? Optional.empty() : Optional.of(issuance.expiresAt());
  }

  /**
   * Reports true when the issued account reached its 24-hour expiry.
   * Unknown or deactivated references report false.
   *
   * @param reference gateway reference, never null
   * @param now caller clock, never null
   * @return true only for a known issuance at or past expiry
   */
  public boolean isExpired(String reference, Instant now) {
    Objects.requireNonNull(reference, "reference");
    Objects.requireNonNull(now, "now");
    Issuance issuance = issuances.get(reference);
    return issuance != null && !now.isBefore(issuance.expiresAt());
  }
}
