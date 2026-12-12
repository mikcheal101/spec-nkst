package contrib.service;

import contrib.domain.Contribution;
import java.util.Objects;
import java.util.Optional;

/**
 * Forward-only reversal for settled contributions (US4, FR-010, T048).
 *
 * <p>A confirmed gateway refund moves a settled record to reversed. Totals
 * drop the reversed amount because totals sum settled records only. The
 * original row stays visible for audit: reversal mutates status in place and
 * never deletes. Callers persist the transition first, then publish the
 * reversed event after commit.
 *
 * <p>Pure static rules: no Spring context, no I/O, no secrets.
 */
public final class ReversalService {

  /**
   * Documented Paystack webhook event confirming a refund completed.
   * Paystack tracks refunds as {@code refund.pending} then
   * {@code refund.processed} (or {@code refund.failed}); only
   * {@code refund.processed} confirms funds left the merchant, so only it
   * reverses. Pending or failed refunds never reverse.
   */
  public static final String REFUND_EVENT_NAME = "refund.processed";

  private ReversalService() {
  }

  /**
   * Applies a gateway event to one contribution.
   *
   * @param contribution target record, never null
   * @param eventName gateway webhook event name; unknown or blank leaves
   *     the record untouched
   * @return the contribution when the refund event applied (including an
   *     idempotent replay on an already-reversed record), empty when the
   *     event is not a confirmed refund
   * @throws IllegalStateException when a confirmed refund arrives for a
   *     record that is not settled or reversed (pending refunds rejected,
   *     forward-only lifecycle enforced by the domain)
   */
  public static Optional<Contribution> applyRefund(
      Contribution contribution, String eventName) {
    Objects.requireNonNull(contribution, "contribution");
    if (!REFUND_EVENT_NAME.equals(eventName)) {
      return Optional.empty();
    }
    if (contribution.getStatus() == Contribution.Status.SETTLED) {
      contribution.transitionTo(Contribution.Status.REVERSED);
      return Optional.of(contribution);
    }
    if (contribution.getStatus() == Contribution.Status.REVERSED) {
      return Optional.of(contribution);
    }
    throw new IllegalStateException("refund applies to settled records only");
  }
}
