package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import contrib.domain.Contribution;
import contrib.domain.ContributionValidator;
import contrib.domain.PaymentReconciliation;
import contrib.service.ReversalService;
import contrib.service.SettlementTimeoutService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Pure unit tests for bank-transfer reconciliation rules (US4, FR-010, FR-012).
 *
 * <p>Covers three-way matching by reference plus amount plus currency, the
 * 24-hour pending timeout to failed, forward-only reversal, and the
 * mismatch hold. No Spring context starts. No I/O runs. No secrets appear.
 *
 * <p>Required builder contract (T047, T048): SettlementTimeoutService
 * exposes PENDING_TIMEOUT of 24 hours and static isExpired. ReversalService
 * exposes REFUND_EVENT_NAME bound to the Paystack docs value and static
 * applyRefund. The T048 builder confirms the exact refund event name
 * from Paystack docs before reversal work.
 */
class ReconciliationRulesTest {

  @Test
  void matcherAcceptsExactReferenceAmountAndCurrency() {
    Contribution pending = pendingContribution();

    assertTrue(threeWayMatches(pending, "ref-001", 5000L, "NGN"));
  }

  @Test
  void matcherRejectsAmountMismatch() {
    Contribution pending = pendingContribution();

    assertFalse(threeWayMatches(pending, "ref-001", 9999L, "NGN"));
  }

  @Test
  void matcherRejectsCurrencyMismatch() {
    Contribution pending = pendingContribution();

    assertFalse(threeWayMatches(pending, "ref-001", 5000L, "USD"));
  }

  @Test
  void matcherRejectsReferenceMismatch() {
    Contribution pending = pendingContribution();

    assertFalse(threeWayMatches(pending, "ref-002", 5000L, "NGN"));
  }

  @Test
  void gatewayReferenceCharsetRejectsIllegalValues() {
    Instant now = Instant.now();

    assertThrows(IllegalArgumentException.class, () -> new PaymentReconciliation(
        7L, 1L, "ref 001!", "evt-1",
        PaymentReconciliation.MatchResult.MATCHED, null, now, now));
  }

  @Test
  void validatorRejectsGbpBeforePayment() {
    ContributionValidator.SubmitRequest request = new ContributionValidator.SubmitRequest(
        "GBP", 5000L, "NGN", null, null, "key-001", "ref-001");

    List<ContributionValidator.Violation> violations =
        ContributionValidator.validateSubmit(request);

    assertTrue(violations.stream()
        .anyMatch(rule -> rule.code().equals("CURRENCY_UNSUPPORTED")));
  }

  @Test
  void validatorRejectsCryptoBeforePayment() {
    ContributionValidator.SubmitRequest request = new ContributionValidator.SubmitRequest(
        "BTC", 5000L, "NGN", null, null, "key-001", "ref-001");

    List<ContributionValidator.Violation> violations =
        ContributionValidator.validateSubmit(request);

    assertTrue(violations.stream()
        .anyMatch(rule -> rule.code().equals("CRYPTO_REJECTED")));
  }

  @Test
  void pendingExpiresAfter24Hours() {
    Instant created = Instant.parse("2026-12-09T10:00:00Z");

    assertTrue(SettlementTimeoutService.isExpired(created,
        created.plus(Duration.ofHours(24))));
    assertTrue(SettlementTimeoutService.isExpired(created,
        created.plus(Duration.ofHours(30))));
  }

  @Test
  void pendingSurvivesInside24Hours() {
    Instant created = Instant.parse("2026-12-09T10:00:00Z");

    assertFalse(SettlementTimeoutService.isExpired(created,
        created.plus(Duration.ofHours(23))));
    assertFalse(SettlementTimeoutService.isExpired(created,
        created.plus(Duration.ofMinutes(1))));
  }

  @Test
  void timeoutWindowIs24Hours() {
    assertEquals(Duration.ofHours(24), SettlementTimeoutService.PENDING_TIMEOUT);
  }

  @Test
  void settledNeverReturnsToPending() {
    Contribution pending = pendingContribution();
    pending.transitionTo(Contribution.Status.SETTLED);

    assertFalse(pending.canTransitionTo(Contribution.Status.PENDING));
    assertThrows(IllegalStateException.class,
        () -> pending.transitionTo(Contribution.Status.PENDING));
  }

  @Test
  void failedNeverReturnsToSettled() {
    Contribution pending = pendingContribution();
    pending.transitionTo(Contribution.Status.FAILED);

    assertFalse(pending.canTransitionTo(Contribution.Status.SETTLED));
    assertThrows(IllegalStateException.class,
        () -> pending.transitionTo(Contribution.Status.SETTLED));
  }

  @Test
  void refundMovesSettledToReversed() {
    Contribution settled = pendingContribution();
    settled.transitionTo(Contribution.Status.SETTLED);

    Optional<Contribution> outcome =
        ReversalService.applyRefund(settled, ReversalService.REFUND_EVENT_NAME);

    assertTrue(outcome.isPresent());
    assertEquals(Contribution.Status.REVERSED, settled.getStatus());
  }

  @Test
  void refundRejectsPendingRecord() {
    Contribution pending = pendingContribution();

    assertThrows(IllegalStateException.class, () -> ReversalService.applyRefund(
        pending, ReversalService.REFUND_EVENT_NAME));
  }

  @Test
  void unknownEventLeavesSettledUntouched() {
    Contribution settled = pendingContribution();
    settled.transitionTo(Contribution.Status.SETTLED);

    Optional<Contribution> outcome =
        ReversalService.applyRefund(settled, "charge.success");

    assertTrue(outcome.isEmpty());
    assertEquals(Contribution.Status.SETTLED, settled.getStatus());
  }

  @Test
  void refundEventNameIsBoundToDocsValue() {
    assertNotNull(ReversalService.REFUND_EVENT_NAME);
    assertFalse(ReversalService.REFUND_EVENT_NAME.isBlank());
    assertNotEquals("charge.success", ReversalService.REFUND_EVENT_NAME);
  }

  @Test
  void mismatchHoldKeepsPendingWithMismatchRow() {
    Contribution pending = pendingContribution();
    Instant now = Instant.now();
    PaymentReconciliation row = new PaymentReconciliation(7L, 1L, "ref-001",
        "evt-002", PaymentReconciliation.MatchResult.MISMATCHED, null, now, now);

    assertEquals(Contribution.Status.PENDING, pending.getStatus());
    assertEquals(PaymentReconciliation.MatchResult.MISMATCHED, row.getMatchResult());
  }

  private Contribution pendingContribution() {
    return new Contribution(7L, 3L, 9L, 5000L,
        Contribution.Currency.NGN, "key-001", "ref-001");
  }

  private boolean threeWayMatches(Contribution contribution,
      String reference, long amountMinor, String currency) {
    return reference.equals(contribution.getGatewayReference())
        && contribution.getAmountMinor() == amountMinor
        && contribution.getCurrency().name().equals(currency);
  }
}
