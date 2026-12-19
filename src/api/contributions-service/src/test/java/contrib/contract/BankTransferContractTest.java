package contrib.contract;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import contrib.config.CurrencyUnsupportedException;
import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.domain.PaymentReconciliation;
import contrib.messaging.ContributionWebhookConsumer;
import contrib.messaging.OutboxRelay;
import contrib.repository.ContributionAuditEventRepository;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import contrib.repository.PaymentReconciliationRepository;
import contrib.service.BankTransferService;
import contrib.service.IdempotencyService;
import contrib.service.ReversalService;
import contrib.service.VirtualAccountService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Contract tests for bank-transfer giving (US4, FR-008, FR-010, FR-011, FR-012).
 *
 * <p>Covers virtual-account issuance per contribution and transfer webhook
 * handling from contracts/contributions-api.openapi.yaml. Issuance returns
 * account number, bank name, minor-unit amount, currency, and reference.
 * A matching webhook settles the pending record exactly once. A duplicate
 * delivery changes zero records. A mismatch keeps pending and stores a
 * mismatched row for the admin review queue. A refund moves settled to
 * reversed and drops the amount from settled totals.
 *
 * <p>Required builder contract (T045, T046, T048): VirtualAccountService
 * takes a Gateway port, exposes issue, and nests the VirtualAccount record.
 * ContributionWebhookConsumer takes both repositories and exposes
 * applyTransfer with church, event, reference, amount, and currency.
 * ReversalService exposes REFUND_EVENT_NAME and static applyRefund.
 * The T048 builder binds REFUND_EVENT_NAME to the Paystack docs value.
 */
class BankTransferContractTest {

  private ContributionRepository contributions;

  private PaymentReconciliationRepository reconciliations;

  private ContributionWebhookConsumer consumer;

  @BeforeEach
  void setUp() {
    contributions = mock(ContributionRepository.class);
    reconciliations = mock(PaymentReconciliationRepository.class);
    consumer = new ContributionWebhookConsumer(contributions, reconciliations);
  }

  @Test
  void issueVirtualAccount_returnsDedicatedDetails() {
    VirtualAccountService accounts = new VirtualAccountService(fixedGateway());

    VirtualAccountService.VirtualAccount details =
        accounts.issue(7L, 11L, 5000L, "NGN", "ref-001");

    assertEquals("0123456789", details.accountNumber());
    assertEquals("Example Bank", details.bankName());
    assertEquals(5000L, details.amountMinor());
    assertEquals("NGN", details.currency());
    assertEquals("ref-001", details.reference());
    assertEquals(11L, details.contributionId());
  }

  @Test
  void issueVirtualAccount_isDedicatedPerContribution() {
    VirtualAccountService.Gateway gateway =
        (churchId, contributionId, amountMinor, currency, reference) ->
            new VirtualAccountService.VirtualAccount("ACCT-" + reference,
                "Example Bank", amountMinor, currency, reference, contributionId);
    VirtualAccountService accounts = new VirtualAccountService(gateway);

    String first = accounts.issue(7L, 11L, 5000L, "NGN", "ref-001").accountNumber();
    String second = accounts.issue(7L, 12L, 5000L, "NGN", "ref-002").accountNumber();

    assertNotEquals(first, second);
  }

  @Test
  void issueVirtualAccount_rejectsUnsupportedCurrency() {
    VirtualAccountService accounts = new VirtualAccountService(fixedGateway());

    assertThrows(IllegalArgumentException.class,
        () -> accounts.issue(7L, 11L, 5000L, "EUR", "ref-001"));
    assertThrows(IllegalArgumentException.class,
        () -> accounts.issue(7L, 11L, 5000L, "BTC", "ref-001"));
  }

  @Test
  void transferWebhook_settlesMatchingPending() {
    Contribution pending = pendingContribution();
    when(reconciliations.findByChurchIdAndGatewayEventId(7L, "evt-001"))
        .thenReturn(Optional.empty());
    when(contributions.findByChurchId(7L)).thenReturn(List.of(pending));
    when(contributions.save(any())).thenAnswer(call -> call.getArgument(0));

    consumer.applyTransfer(7L, "evt-001", "ref-001", 5000L, "NGN");

    assertEquals(Contribution.Status.SETTLED, pending.getStatus());
    ArgumentCaptor<PaymentReconciliation> saved =
        ArgumentCaptor.forClass(PaymentReconciliation.class);
    verify(reconciliations).save(saved.capture());
    assertEquals(PaymentReconciliation.MatchResult.MATCHED,
        saved.getValue().getMatchResult());
  }

  @Test
  void duplicateWebhook_ignoredKeepsOneSettledRecord() {
    Contribution pending = pendingContribution();
    when(reconciliations.findByChurchIdAndGatewayEventId(7L, "evt-001"))
        .thenReturn(Optional.empty());
    when(contributions.findByChurchId(7L)).thenReturn(List.of(pending));
    when(contributions.save(any())).thenAnswer(call -> call.getArgument(0));
    consumer.applyTransfer(7L, "evt-001", "ref-001", 5000L, "NGN");
    assertEquals(Contribution.Status.SETTLED, pending.getStatus());

    PaymentReconciliation stored = new PaymentReconciliation(7L, 1L, "ref-001",
        "evt-001", PaymentReconciliation.MatchResult.MATCHED, null,
        Instant.now(), Instant.now());
    when(reconciliations.findByChurchIdAndGatewayEventId(7L, "evt-001"))
        .thenReturn(Optional.of(stored));
    consumer.applyTransfer(7L, "evt-001", "ref-001", 5000L, "NGN");

    verify(contributions, times(1)).save(any());
    assertEquals(Contribution.Status.SETTLED, pending.getStatus());
  }

  @Test
  void sameEventIdWithNewAmount_keepsOriginalAmountWithSingleSave() {
    Contribution pending = pendingContribution();
    when(reconciliations.findByChurchIdAndGatewayEventId(7L, "evt-001"))
        .thenReturn(Optional.empty());
    when(contributions.findByChurchId(7L)).thenReturn(List.of(pending));
    when(contributions.save(any())).thenAnswer(call -> call.getArgument(0));
    consumer.applyTransfer(7L, "evt-001", "ref-001", 5000L, "NGN");
    assertEquals(Contribution.Status.SETTLED, pending.getStatus());

    PaymentReconciliation stored = new PaymentReconciliation(7L, 1L, "ref-001",
        "evt-001", PaymentReconciliation.MatchResult.MATCHED, null,
        Instant.now(), Instant.now());
    when(reconciliations.findByChurchIdAndGatewayEventId(7L, "evt-001"))
        .thenReturn(Optional.of(stored));
    consumer.applyTransfer(7L, "evt-001", "ref-001", 9999L, "NGN");

    assertEquals(5000L, pending.getAmountMinor());
    assertEquals(Contribution.Status.SETTLED, pending.getStatus());
    verify(contributions, times(1)).save(any());
    ArgumentCaptor<PaymentReconciliation> saved =
        ArgumentCaptor.forClass(PaymentReconciliation.class);
    verify(reconciliations, times(1)).save(saved.capture());
    assertEquals(PaymentReconciliation.MatchResult.MATCHED,
        saved.getValue().getMatchResult());
  }

  @Test
  void mismatchWebhook_staysPendingWithReviewSignal() {
    Contribution pending = pendingContribution();
    when(reconciliations.findByChurchIdAndGatewayEventId(7L, "evt-002"))
        .thenReturn(Optional.empty());
    when(contributions.findByChurchId(7L)).thenReturn(List.of(pending));

    consumer.applyTransfer(7L, "evt-002", "ref-001", 9999L, "NGN");
    assertEquals(Contribution.Status.PENDING, pending.getStatus());
    ArgumentCaptor<PaymentReconciliation> saved =
        ArgumentCaptor.forClass(PaymentReconciliation.class);
    verify(reconciliations).save(saved.capture());
    assertEquals(PaymentReconciliation.MatchResult.MISMATCHED,
        saved.getValue().getMatchResult());
    verify(contributions, never()).save(any());
  }
  @Test
  void unknownReferenceWebhook_staysUnmatched() {
    when(reconciliations.findByChurchIdAndGatewayEventId(7L, "evt-009"))
        .thenReturn(Optional.empty());
    when(contributions.findByChurchId(7L)).thenReturn(List.of());
    consumer.applyTransfer(7L, "evt-009", "ref-unknown", 5000L, "NGN");
    ArgumentCaptor<PaymentReconciliation> saved =
        ArgumentCaptor.forClass(PaymentReconciliation.class);
    verify(reconciliations).save(saved.capture());
    assertEquals(PaymentReconciliation.MatchResult.UNMATCHED,
        saved.getValue().getMatchResult());
    verify(contributions, never()).save(any());
  }

  @Test
  void refundWebhook_movesSettledToReversedWithTotalsDrop() {
    String refundEvent = ReversalService.REFUND_EVENT_NAME;
    assertNotNull(refundEvent);
    assertFalse(refundEvent.isBlank());
    assertNotEquals("charge.success", refundEvent);

    Contribution settled = pendingContribution();
    settled.transitionTo(Contribution.Status.SETTLED);
    Optional<Contribution> outcome = ReversalService.applyRefund(settled, refundEvent);

    assertTrue(outcome.isPresent());
    assertEquals(Contribution.Status.REVERSED, settled.getStatus());
    Contribution other = new Contribution(7L, 3L, 9L, 3000L,
        Contribution.Currency.NGN, "key-002", "ref-002");
    other.transitionTo(Contribution.Status.SETTLED);
    assertEquals(3000L, settledSubtotal(List.of(settled, other)));
  }

  @Test
  void bankTransferGbpOnPaystackRailIs422WithZeroRows() {
    ContributionRepository rows = mock(ContributionRepository.class);
    ContributionCategoryRepository categories = mock(ContributionCategoryRepository.class);
    ContributionAuditEventRepository audits = mock(ContributionAuditEventRepository.class);
    IdempotencyService idempotency = mock(IdempotencyService.class);
    OutboxRelay outbox = mock(OutboxRelay.class);
    when(categories.findByChurchIdAndId(7L, 3L)).thenReturn(Optional.of(
        new ContributionCategory(7L, "Mission", ContributionCategory.CategoryType.OFFERING,
            ContributionCategory.Currency.GBP, true, 100L, 100_000L)));
    AtomicInteger gatewayCalls = new AtomicInteger();
    VirtualAccountService.Gateway ngnOnly = new VirtualAccountService.Gateway() {
      @Override
      public VirtualAccountService.VirtualAccount request(Long churchId, Long contributionId,
          long amountMinor, String currency, String reference) {
        gatewayCalls.incrementAndGet();
        return new VirtualAccountService.VirtualAccount("0123456789", "Example Bank",
            amountMinor, currency, reference, contributionId);
      }

      @Override
      public boolean supports(String currency) {
        return "NGN".equals(currency);
      }
    };
    BankTransferService transfer = new BankTransferService(rows, categories, audits,
        idempotency, outbox, new VirtualAccountService(ngnOnly));

    CurrencyUnsupportedException ex = assertThrows(CurrencyUnsupportedException.class,
        () -> transfer.submitBankTransfer(new BankTransferService.BankTransferCommand(
            7L, 3L, 9L, 5000L, "gbp", "key-gbp", "member-1", "corr-1")));

    assertEquals("GBP", ex.currency());
    assertEquals(0, gatewayCalls.get());
    verify(rows, never()).save(any());
    verify(idempotency, never()).findExisting(any(), any(), any());
  }

  @Test
  void ngnSettlementNeverSettlesGbpPending() {
    Contribution gbp = new Contribution(7L, 3L, 9L, 5000L,
        Contribution.Currency.GBP, "key-gbp", "ref-gbp");
    when(reconciliations.findByChurchIdAndGatewayEventId(7L, "evt-gbp"))
        .thenReturn(Optional.empty());
    when(contributions.findByChurchId(7L)).thenReturn(List.of(gbp));

    consumer.applyTransfer(7L, "evt-gbp", "ref-gbp", 5000L, "NGN");

    assertEquals(Contribution.Status.PENDING, gbp.getStatus());
    ArgumentCaptor<PaymentReconciliation> saved =
        ArgumentCaptor.forClass(PaymentReconciliation.class);
    verify(reconciliations).save(saved.capture());
    assertEquals(PaymentReconciliation.MatchResult.MISMATCHED,
        saved.getValue().getMatchResult());
    verify(contributions, never()).save(any());
  }

  private VirtualAccountService.Gateway fixedGateway() {
    return (churchId, contributionId, amountMinor, currency, reference) ->
        new VirtualAccountService.VirtualAccount("0123456789",
            "Example Bank", amountMinor, currency, reference, contributionId);
  }

  private Contribution pendingContribution() {
    return new Contribution(7L, 3L, 9L, 5000L,
        Contribution.Currency.NGN, "key-001", "ref-001");
  }

  private long settledSubtotal(List<Contribution> records) {
    return records.stream()
        .filter(record -> record.getStatus() == Contribution.Status.SETTLED)
        .mapToLong(Contribution::getAmountMinor)
        .sum();
  }
}
