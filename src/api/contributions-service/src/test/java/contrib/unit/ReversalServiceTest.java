package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import contrib.domain.Contribution;
import contrib.service.ReversalService;
import java.util.Optional;
import org.junit.jupiter.api.Test;

// Forward-only refund reversal rules (US4, FR-010, T048). No Spring, no I/O.
class ReversalServiceTest {

  @Test
  void refundProcessed_movesSettledToReversed() {
    Contribution settled = settled();

    Optional<Contribution> outcome =
        ReversalService.applyRefund(settled, ReversalService.REFUND_EVENT_NAME);

    assertTrue(outcome.isPresent());
    assertEquals(Contribution.Status.REVERSED, settled.getStatus());
  }

  @Test
  void refundProcessed_isIdempotentOnAlreadyReversed() {
    Contribution reversed = settled();
    reversed.transitionTo(Contribution.Status.REVERSED);

    Optional<Contribution> outcome =
        ReversalService.applyRefund(reversed, ReversalService.REFUND_EVENT_NAME);

    assertTrue(outcome.isPresent());
    assertEquals(Contribution.Status.REVERSED, reversed.getStatus());
  }

  @Test
  void nonRefundEvents_leaveRecordUntouched() {
    Contribution settled = settled();

    for (String event : new String[] {"charge.success", "refund.pending",
        "refund.failed", " ", null}) {
      assertTrue(ReversalService.applyRefund(settled, event).isEmpty());
      assertEquals(Contribution.Status.SETTLED, settled.getStatus());
    }
  }

  @Test
  void refundOnPending_throws() {
    Contribution pending = new Contribution(7L, 3L, 9L, 5000L,
        Contribution.Currency.NGN, "key-001", "ref-001");

    assertThrows(IllegalStateException.class,
        () -> ReversalService.applyRefund(pending, ReversalService.REFUND_EVENT_NAME));
  }

  @Test
  void refundOnFailed_throws() {
    Contribution failed = new Contribution(7L, 3L, 9L, 5000L,
        Contribution.Currency.NGN, "key-001", "ref-001");
    failed.transitionTo(Contribution.Status.FAILED);

    assertThrows(IllegalStateException.class,
        () -> ReversalService.applyRefund(failed, ReversalService.REFUND_EVENT_NAME));
  }

  @Test
  void nullContribution_throws() {
    assertThrows(NullPointerException.class,
        () -> ReversalService.applyRefund(null, ReversalService.REFUND_EVENT_NAME));
  }

  private Contribution settled() {
    Contribution contribution = new Contribution(7L, 3L, 9L, 5000L,
        Contribution.Currency.NGN, "key-001", "ref-001");
    contribution.transitionTo(Contribution.Status.SETTLED);
    return contribution;
  }
}
