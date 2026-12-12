package contrib.service;

import contrib.config.ErrorHandler;
import contrib.domain.Contribution;
import contrib.domain.ContributionAuditEvent;
import contrib.domain.ContributionCategory;
import contrib.domain.ContributionValidator;
import contrib.domain.ContributionValidator.SubmitRequest;
import contrib.domain.ContributionValidator.Violation;
import contrib.messaging.OutboxRelay;
import contrib.repository.ContributionAuditEventRepository;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Bank-transfer initiate (US4). Persists pending, issues a dedicated virtual account, no gateway checkout. */
@Service
public class BankTransferService {
  private static final Logger LOG = LoggerFactory.getLogger(BankTransferService.class);
  public record BankTransferCommand(Long churchId, Long categoryId, Long memberId, Long amountMinor,
      String currency, String key, String actor, String corr) {}

  public record BankTransferResult(Contribution contribution,
      VirtualAccountService.VirtualAccount account, boolean replayed) {}

  private final ContributionRepository contributions;
  private final ContributionCategoryRepository categories;
  private final ContributionAuditEventRepository audits;
  private final IdempotencyService idempotency;
  private final OutboxRelay outbox;
  private final VirtualAccountService accounts;

  public BankTransferService(ContributionRepository contributions,
      ContributionCategoryRepository cats, ContributionAuditEventRepository audits,
      IdempotencyService idempotency, OutboxRelay outbox, VirtualAccountService accounts) {
    this.contributions = Objects.requireNonNull(contributions, "contributions");
    this.categories = Objects.requireNonNull(cats, "categories");
    this.audits = Objects.requireNonNull(audits, "audits");
    this.idempotency = Objects.requireNonNull(idempotency, "idempotency");
    this.outbox = Objects.requireNonNull(outbox, "outbox");
    this.accounts = Objects.requireNonNull(accounts, "accounts");
  }

  /** Persists pending and issues a dedicated virtual account. No gateway checkout. */
  @Transactional
  public BankTransferResult submitBankTransfer(BankTransferCommand cmd) {
    Objects.requireNonNull(cmd, "command");
    ContributionCategory category = categories.findByChurchIdAndId(cmd.churchId(), cmd.categoryId()).orElseThrow(ErrorHandler.ScopeDeniedException::new);
    if (!category.isActive()) {
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "CATEGORY_INACTIVE");
    }
    throwIfInvalid(ContributionValidator.validateSubmit(new SubmitRequest(cmd.currency(), cmd.amountMinor(), category.getCurrency().name(), category.getMinAmountMinor(), category.getMaxAmountMinor(), cmd.key(), null)));
    Contribution.Currency currency = parseCurrency(cmd.currency());
    Optional<Contribution> existing = idempotency.findExisting(cmd.churchId(), cmd.key());
    if (existing.isPresent()) {
      Contribution original = idempotency.replayOrThrow(cmd.churchId(), cmd.key(), attempt(cmd, currency, existing.get().getGatewayReference()), cmd.corr()).orElseThrow(ErrorHandler.ReferenceConflictException::new);
      return replay(original);
    }
    String reference = "c-" + UUID.randomUUID().toString().replace("-", "");
    Contribution saved;
    try {
      saved = persist(new Contribution(cmd.churchId(), cmd.categoryId(), cmd.memberId(), cmd.amountMinor(), currency, cmd.key(), reference));
    } catch (DataIntegrityViolationException conflict) {
      Contribution original = idempotency.replayOrThrow(cmd.churchId(), cmd.key(), attempt(cmd, currency, reference), cmd.corr()).orElseThrow(ErrorHandler.ReferenceConflictException::new);
      return replay(original);
    }
    VirtualAccountService.VirtualAccount account = issueAccount(saved);
    emit(cmd.churchId(), cmd.actor(), "pending", saved, "SUBMITTED", cmd.corr());
    return new BankTransferResult(saved, account, false);
  }

  /** Replays one claimed key; a final record releases its account and conflicts. */
  private BankTransferResult replay(Contribution original) {
    if (original.getStatus() != Contribution.Status.PENDING) {
      accounts.release(original.getGatewayReference());
      throw new ResponseStatusException(HttpStatus.CONFLICT, "CONTRIBUTION_FINAL");
    }
    return new BankTransferResult(original, issueAccount(original), true);
  }

  private IdempotencyService.Attempt attempt(BankTransferCommand cmd, Contribution.Currency currency, String reference) {
    return new IdempotencyService.Attempt(cmd.categoryId(), cmd.memberId(), cmd.amountMinor(), currency, reference);
  }

  /** Persists one row; a lost optimistic-lock race retries via caller redelivery. */
  private Contribution persist(Contribution contribution) {
    try {
      return contributions.save(contribution);
    } catch (ObjectOptimisticLockingFailureException ex) {
      LOG.warn("code=OPTIMISTIC_LOCK_RETRY church={}", contribution.getChurchId());
      throw new ErrorHandler.RetryableFaultException();
    }
  }

  /** Issues the dedicated virtual account for one persisted pending record. */
  private VirtualAccountService.VirtualAccount issueAccount(Contribution contribution) {
    try {
      return accounts.issue(contribution.getChurchId(), contribution.getId(), contribution.getAmountMinor(), contribution.getCurrency().name(), contribution.getGatewayReference());
    } catch (IllegalArgumentException ex) {
      throw new ErrorHandler.ValidationFailedException("currency");
    }
  }

  /**
   * Paystack Gateway port adapter (T062). Customer identity and preferred bank come from
   * deployment configuration; a missing value fails closed before any gateway call.
   */
  @Configuration
  static class BankTransferGatewayConfig {
    @Bean
    static VirtualAccountService.Gateway bankTransferGateway(PaystackClient paystack,
        @Value("${paystack.dedicated-account.preferred-bank:}") String preferredBank,
        @Value("${paystack.dedicated-account.customer-email:}") String email,
        @Value("${paystack.dedicated-account.customer-first-name:}") String firstName,
        @Value("${paystack.dedicated-account.customer-last-name:}") String lastName,
        @Value("${paystack.dedicated-account.customer-phone:}") String phone,
        @Value("${paystack.dedicated-account.country:NG}") String country) {
      PaystackClient.DedicatedCustomer customer = new PaystackClient.DedicatedCustomer(email, firstName, lastName, phone, country);
      return (churchId, contributionId, amountMinor, currency, reference) -> {
        requireConfigured(customer, preferredBank);
        PaystackClient.DedicatedAccount assigned = paystack.assignDedicatedAccount(customer, preferredBank, reference);
        return new VirtualAccountService.VirtualAccount(assigned.accountNumber(), assigned.bankName(), amountMinor, currency, reference, contributionId);
      };
    }

    /** Fails closed when deployment configuration is incomplete. */
    private static void requireConfigured(PaystackClient.DedicatedCustomer customer, String preferredBank) {
      boolean missing = Stream.of(customer.email(), customer.firstName(), customer.lastName(), customer.phone(), customer.country(), preferredBank).anyMatch(value -> value == null || value.isBlank());
      if (missing) {
        throw new ErrorHandler.RetryableFaultException();
      }
    }
  }

  private void emit(Long churchId, String actorId, String status, Contribution contribution, String reason, String corrId) {
    ContributionAuditEvent audit = audits.save(new ContributionAuditEvent(churchId, actorId == null || actorId.isBlank() ? "system" : actorId, status, ContributionAuditEvent.EntityType.CONTRIBUTION, contribution.getId(), reason, Instant.now()));
    outbox.publishAfterCommit(status, audit, Map.of("id", contribution.getId(), "churchId", churchId, "categoryId", contribution.getCategoryId(), "memberId", contribution.getMemberId(), "amountMinor", contribution.getAmountMinor(), "currency", contribution.getCurrency().name(), "status", status, "gatewayReference", contribution.getGatewayReference()), corrId);
  }

  private Contribution.Currency parseCurrency(String currency) {
    try {
      return Contribution.Currency.valueOf(currency.trim().toUpperCase());
    } catch (RuntimeException ex) {
      throw new ErrorHandler.ValidationFailedException("currency");
    }
  }

  private void throwIfInvalid(List<Violation> violations) {
    if (violations.isEmpty()) {
      return;
    }
    Violation first = violations.get(0);
    if ("CURRENCY_MISMATCH".equals(first.code())) {
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, first.code());
    }
    throw new ErrorHandler.ValidationFailedException(first.field());
  }
}
