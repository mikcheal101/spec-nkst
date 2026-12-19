package contrib.service;

import contrib.config.CurrencyUnsupportedException;
import contrib.config.ErrorHandler;
import contrib.domain.Contribution;
import contrib.domain.ContributionAuditEvent;
import contrib.domain.ContributionCategory;
import contrib.domain.ContributionChannel;
import contrib.domain.ContributionValidator;
import contrib.domain.CurrencyCodes;
import contrib.domain.ContributionValidator.SubmitRequest;
import contrib.domain.ContributionValidator.Violation;
import contrib.domain.PaymentReconciliation;
import contrib.gateway.CheckoutGateway;
import contrib.messaging.OutboxRelay;
import contrib.repository.ContributionAuditEventRepository;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import contrib.repository.PaymentReconciliationRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Submit plus settle for checkout giving (T025, US1). Zero secrets. */
@Service
public class ContributionService {
  private static final Logger LOG = LoggerFactory.getLogger(ContributionService.class);
  public record SubmitCommand(Long churchId, Long categoryId, Long memberId, Long amountMinor,
      String currency, String key, String email, String actor, String corr,
      ContributionChannel channel) {
    public SubmitCommand(Long churchId, Long categoryId, Long memberId, Long amountMinor,
        String currency, String key, String email, String actor, String corr) {
      this(churchId, categoryId, memberId, amountMinor, currency, key, email, actor, corr, null);
    }
  }
  public record SubmitResult(Contribution contribution, String checkoutUrl, boolean replayed) {}
  public record SettleCommand(Long churchId, String gatewayEventId, String gatewayReference,
      Long amountMinor, String currency, boolean success, String actor, String corr) {}
  private final ContributionRepository contributions;
  private final ContributionCategoryRepository categories;
  private final PaymentReconciliationRepository reconciliations;
  private final ContributionAuditEventRepository audits;
  private final IdempotencyService idempotency;
  private final OutboxRelay outbox;
  private final CheckoutGateway gateway;
  private final CheckoutClient checkout;
  private final VirtualAccountService accounts;
  public ContributionService(ContributionRepository contributions, ContributionCategoryRepository cats,
      PaymentReconciliationRepository recons, ContributionAuditEventRepository audits, IdempotencyService idempotency,
      OutboxRelay outbox, CheckoutGateway gateway, VirtualAccountService accounts) {
    this.contributions = Objects.requireNonNull(contributions, "contributions");
    this.categories = Objects.requireNonNull(cats, "categories");
    this.reconciliations = Objects.requireNonNull(recons, "reconciliations");
    this.audits = Objects.requireNonNull(audits, "audits");
    this.idempotency = Objects.requireNonNull(idempotency, "idempotency");
    this.outbox = Objects.requireNonNull(outbox, "outbox");
    this.gateway = Objects.requireNonNull(gateway, "gateway");
    this.checkout = new CheckoutClient(this.gateway);
    this.accounts = Objects.requireNonNull(accounts, "accounts");
  }

  /** Validates, claims the key row-first, then initializes the gateway. */
  @Transactional
  public SubmitResult submit(SubmitCommand cmd) {
    Objects.requireNonNull(cmd, "command");
    ContributionCategory category = categories.findByChurchIdAndId(cmd.churchId(), cmd.categoryId()).orElseThrow(ErrorHandler.ScopeDeniedException::new);
    if (!category.isActive()) {
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "CATEGORY_INACTIVE");
    }
    throwIfInvalid(ContributionValidator.validateSubmit(new SubmitRequest(cmd.currency(), cmd.amountMinor(), category.getCurrency().name(), category.getMinAmountMinor(), category.getMaxAmountMinor(), cmd.key(), null)), cmd.currency());
    Contribution.Currency currency = parseCurrency(cmd.currency());
    Optional<Contribution> existing =
        idempotency.findExisting(cmd.churchId(), cmd.memberId(), cmd.key());
    if (existing.isPresent()) {
      Contribution original = idempotency.replayOrThrow(cmd.churchId(), cmd.key(), attempt(cmd, currency, existing.get().getGatewayReference()), cmd.corr()).orElseThrow(ErrorHandler.ReferenceConflictException::new);
      return new SubmitResult(original, null, true);
    }
    String reference = "c-" + UUID.randomUUID().toString().replace("-", "");
    Contribution saved;
    try {
      saved = persist(new Contribution(cmd.churchId(), cmd.categoryId(), cmd.memberId(), cmd.amountMinor(), currency, cmd.key(), reference, cmd.channel() == null ? ContributionChannel.PAYSTACK_CHECKOUT : cmd.channel()));
    } catch (DataIntegrityViolationException conflict) {
      Contribution original = idempotency.replayOrThrow(cmd.churchId(), cmd.key(), attempt(cmd, currency, reference), cmd.corr()).orElseThrow(ErrorHandler.ReferenceConflictException::new);
      return new SubmitResult(original, null, true);
    }
    String checkoutUrl = initialize(cmd, currency, reference);
    emit(cmd.churchId(), cmd.actor(), "pending", saved, "SUBMITTED", cmd.corr());
    return new SubmitResult(saved, checkoutUrl, false);
  }

  private IdempotencyService.Attempt attempt(SubmitCommand cmd, Contribution.Currency currency, String reference) {
    return new IdempotencyService.Attempt(cmd.categoryId(), cmd.memberId(), cmd.amountMinor(), currency, reference);
  }

  /** Settles a verified webhook exactly once. Duplicates change zero records. */
  @Transactional
  public Optional<Contribution> settle(SettleCommand cmd) {
    Objects.requireNonNull(cmd, "command");
    Optional<PaymentReconciliation> seen = reconciliations.findByChurchIdAndGatewayEventId(cmd.churchId(), cmd.gatewayEventId());
    if (seen.isPresent()) {
      return contributions.findByChurchIdAndId(cmd.churchId(), seen.get().getContributionId());
    }
    Optional<Contribution> match = contributions.findByChurchIdAndGatewayReference(cmd.churchId(), cmd.gatewayReference());
    if (match.isEmpty()) {
      reconcile(cmd, null, PaymentReconciliation.MatchResult.UNMATCHED);
      return Optional.empty();
    }
    Contribution contribution = match.get();
    PaystackClient.Verification verified = checkout.verify(cmd.gatewayReference(), cmd.corr());
    boolean amountsMatch = verified.matches(contribution.getAmountMinor(), contribution.getCurrency().name()) && Objects.equals(cmd.amountMinor(), contribution.getAmountMinor()) && cmd.currency().equalsIgnoreCase(contribution.getCurrency().name());
    if (!amountsMatch) {
      reconcile(cmd, contribution.getId(), PaymentReconciliation.MatchResult.MISMATCHED);
      return Optional.empty();
    }
    if (!cmd.success() || !verified.success()) {
      return Optional.of(transition(cmd, contribution, Contribution.Status.FAILED, "GATEWAY_DECLINED", "failed"));
    }
    return Optional.of(transition(cmd, contribution, Contribution.Status.SETTLED, "GATEWAY_CONFIRMED", "settled"));
  }

  private Contribution transition(SettleCommand cmd, Contribution contribution,
      Contribution.Status next, String reason, String event) {
    boolean changed = contribution.canTransitionTo(next);
    if (changed) {
      contribution.transitionTo(next);
      persist(contribution);
      accounts.release(contribution.getGatewayReference());
    }
    reconcile(cmd, contribution.getId(), PaymentReconciliation.MatchResult.MATCHED);
    if (changed) {
      emit(cmd.churchId(), cmd.actor(), event, contribution, reason, cmd.corr());
    }
    return contribution;
  }

  /** Persists one row; a lost optimistic-lock race retries via webhook redelivery. */
  private Contribution persist(Contribution contribution) {
    try {
      return contributions.save(contribution);
    } catch (ObjectOptimisticLockingFailureException ex) {
      LOG.warn("code=OPTIMISTIC_LOCK_RETRY church={}", contribution.getChurchId());
      throw new ErrorHandler.RetryableFaultException();
    }
  }

  private void emit(Long churchId, String actorId, String status, Contribution contribution, String reason, String corrId) {
    ContributionAuditEvent audit = audits.save(new ContributionAuditEvent(churchId, actorId == null || actorId.isBlank() ? "system" : actorId, status, ContributionAuditEvent.EntityType.CONTRIBUTION, contribution.getId(), reason, Instant.now()));
    outbox.publishAfterCommit(status, audit, Map.of("id", contribution.getId(), "churchId", churchId, "categoryId", contribution.getCategoryId(), "memberId", contribution.getMemberId(), "amountMinor", contribution.getAmountMinor(), "currency", contribution.getCurrency().name(), "status", status, "gatewayReference", contribution.getGatewayReference()), corrId);
  }

  private void reconcile(SettleCommand cmd, Long contributionId, PaymentReconciliation.MatchResult result) {
    reconciliations.save(new PaymentReconciliation(cmd.churchId(), contributionId, cmd.gatewayReference(), cmd.gatewayEventId(), result, null, Instant.now(), Instant.now()));
  }

  private String initialize(SubmitCommand cmd, Contribution.Currency currency, String reference) {
    return checkout.initialize(gatewayEmail(cmd.email(), cmd.memberId(), cmd.churchId()),
        cmd.amountMinor(), currency.name(), reference, cmd.corr());
  }

  static String gatewayEmail(String email, Long memberId, Long churchId) {
    if (email != null && !email.isBlank()) {
      return email.trim();
    }
    return "member-" + memberId + "@church-" + churchId + ".invalid";
  }

  private Contribution.Currency parseCurrency(String currency) {
    try {
      return Contribution.Currency.valueOf(CurrencyCodes.normalize(currency));
    } catch (RuntimeException ex) {
      throw new ErrorHandler.ValidationFailedException("currency");
    }
  }

  private void throwIfInvalid(List<Violation> violations, String currency) {
    if (violations.isEmpty()) {
      return;
    }
    Violation first = violations.get(0);
    if ("CURRENCY_MISMATCH".equals(first.code())) {
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, first.code());
    }
    if ("CURRENCY_UNSUPPORTED".equals(first.code())) {
      throw new CurrencyUnsupportedException(currency);
    }
    throw new ErrorHandler.ValidationFailedException(first.field());
  }
}
