package contrib.service;

import contrib.config.VirtualAccountUnavailableException;
import contrib.domain.CurrencyCodes;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Dedicated virtual-account issuance for bank-transfer giving (FR-008). */
@Service
public class VirtualAccountService {

  private static final Logger LOG = LoggerFactory.getLogger(VirtualAccountService.class);

  /** Virtual-account lifetime: 24 hours without payment, then failed. */
  public static final Duration ACCOUNT_TTL = Duration.ofHours(24);

  /** Deactivation attempts before release gives up and keeps the saved status. */
  public static final int RELEASE_ATTEMPTS = 3;

  /** Gateway port. The default deactivate is a no-op for test doubles. */
  @FunctionalInterface
  public interface Gateway {
    VirtualAccount request(Long churchId, Long contributionId, long amountMinor,
        String currency, String reference);

    /** Reports whether this rail can carry the currency. Defaults to unrestricted. */
    default boolean supports(String currency) {
      return true;
    }

    default void deactivate(String reference) {
    }
  }

  /** Gateway-issued account details echoed back to the member. */
  public record VirtualAccount(
      String accountNumber,
      String bankName,
      String accountName,
      long amountMinor,
      String currency,
      String reference,
      long contributionId) {
    public VirtualAccount(String accountNumber, String bankName, long amountMinor,
        String currency, String reference, long contributionId) {
      this(accountNumber, bankName, "", amountMinor, currency, reference, contributionId);
    }

    public VirtualAccount {
      Objects.requireNonNull(accountNumber, "accountNumber");
      Objects.requireNonNull(bankName, "bankName");
      Objects.requireNonNull(accountName, "accountName");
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

  /** Issuance store keyed by gateway reference; shared across service instances. */
  public interface IssuanceStore {
    Optional<Issuance> find(String reference);

    Issuance claim(String reference, Supplier<Issuance> issued);

    void remove(String reference);
  }

  private final Gateway gateway;
  private final IssuanceStore store;
  private final Counter deactivateFailures;

  public VirtualAccountService(Gateway gateway) {
    this(gateway, new InMemoryIssuanceStore(), null);
  }

  public VirtualAccountService(Gateway gateway, IssuanceStore store) {
    this(gateway, store, null);
  }

  @Autowired
  public VirtualAccountService(Gateway gateway, IssuanceStore store, MeterRegistry registry) {
    this.gateway = Objects.requireNonNull(gateway, "gateway");
    this.store = Objects.requireNonNull(store, "store");
    this.deactivateFailures = registry == null ? null
        : registry.counter("contrib.virtual_account.deactivate_failures");
  }

  /** Issues one dedicated account; the store pre-check plus atomic claim dedupes instances. */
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
    Optional<Issuance> prior = store.find(reference);
    if (prior.isPresent()) {
      return prior.get().account();
    }
    String code = CurrencyGate.require(gateway, currency);
    return store.claim(reference, () -> new Issuance(
        Objects.requireNonNull(
            gateway.request(churchId, contributionId, amountMinor, code, reference)),
        Instant.now().plus(ACCOUNT_TTL))).account();
  }

  /**
   * Replays a recorded issuance; only a genuine store miss for a currency this
   * rail can still carry re-issues. The new-submission currency policy never
   * applies to a stored intent, so a legacy non-NGN row reports the lost
   * issuance instead of becoming a currency rejection.
   */
  public VirtualAccount replay(Long churchId, Long contributionId, long amountMinor,
      String currency, String reference) {
    Objects.requireNonNull(currency, "currency");
    Optional<Issuance> prior = store.find(Objects.requireNonNull(reference, "reference"));
    if (prior.isPresent()) {
      return prior.get().account();
    }
    String code = CurrencyCodes.normalize(currency);
    if (code == null || !CurrencyCodes.isAccepted(code) || !gateway.supports(code)) {
      throw new VirtualAccountUnavailableException();
    }
    return issue(churchId, contributionId, amountMinor, currency, reference);
  }

  /** Rejects a currency the deployment rail cannot carry before any row is written. */
  public void requireSupported(String currency) {CurrencyGate.require(gateway, currency);}

  /** Deactivates the account so the gateway recycles its quota. */
  public void deactivate(String reference) {
    Objects.requireNonNull(reference, "reference");
    try {
      gateway.deactivate(reference);
    } catch (RuntimeException ex) {
      countFailure();
      throw ex;
    } finally {
      store.remove(reference);
    }
  }

  /** Best-effort release: retries deactivate, then counts and logs instead of rolling back. */
  public void release(String reference) {
    if (reference == null || reference.isBlank()) {
      return;
    }
    for (int attempt = 1; attempt <= RELEASE_ATTEMPTS; attempt++) {
      try {
        deactivate(reference);
        return;
      } catch (RuntimeException ex) {
        LOG.warn("code=VIRTUAL_ACCOUNT_DEACTIVATE_FAILED attempt={}", attempt);
      }
    }
  }

  private void countFailure() {
    if (deactivateFailures != null) {
      deactivateFailures.increment();
    }
  }

  /** Reports the 24-hour expiry recorded at issuance. */
  public Optional<Instant> accountExpiresAt(String reference) {
    Objects.requireNonNull(reference, "reference");
    return store.find(reference).map(Issuance::expiresAt);
  }

  /** Reports true when the issued account reached its 24-hour expiry. */
  public boolean isExpired(String reference, Instant now) {
    Objects.requireNonNull(reference, "reference");
    Objects.requireNonNull(now, "now");
    Optional<Issuance> issuance = store.find(reference);
    return issuance.isPresent() && !now.isBefore(issuance.get().expiresAt());
  }
}
