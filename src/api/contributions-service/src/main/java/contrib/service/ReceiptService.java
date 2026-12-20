package contrib.service;

import contrib.domain.Contribution;
import java.time.Instant;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Read-only receipt projection of one settled contribution (FR-027).
 *
 * <p>A pending, failed, or reversed intent has no receipt: the read is
 * rejected with 409 before any projection is built. A settled intent yields
 * the gateway reference, the exact amount and currency, the settlement
 * instant, the SETTLED status, and plain share text for the share sheet.
 */
@Service
public class ReceiptService {

  /** Receipt shape from contributions-api.openapi.yaml. */
  public record Receipt(String reference, long amountMinor, String currency,
      Instant settledAt, String status, String shareText) {
    public Receipt {
      Objects.requireNonNull(reference, "reference");
      Objects.requireNonNull(currency, "currency");
      Objects.requireNonNull(settledAt, "settledAt");
      Objects.requireNonNull(status, "status");
      Objects.requireNonNull(shareText, "shareText");
    }
  }

  /**
   * Projects one settled contribution.
   *
   * @param contribution the stored intent, never null
   * @return the receipt projection
   * @throws ResponseStatusException with 409 when the intent is not settled
   */
  public Receipt of(Contribution contribution) {
    Objects.requireNonNull(contribution, "contribution");
    if (contribution.getStatus() != Contribution.Status.SETTLED) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "CONTRIBUTION_NOT_SETTLED");
    }
    String reference = Objects.requireNonNull(contribution.getGatewayReference(),
        "gatewayReference");
    String currency = contribution.getCurrency().name();
    long amountMinor = contribution.getAmountMinor();
    return new Receipt(reference, amountMinor, currency, contribution.getUpdatedAt(),
        Contribution.Status.SETTLED.name(), shareText(currency, amountMinor, reference));
  }

  // Plain text only: no emoji, no secrets, no member identity.
  private static String shareText(String currency, long amountMinor, String reference) {
    return "Contribution of " + currency + " " + amountMinor
        + " minor units settled. Reference: " + reference + ".";
  }
}
