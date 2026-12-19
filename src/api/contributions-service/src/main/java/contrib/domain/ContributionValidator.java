package contrib.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pure contribution validator enforcing data-model sections 2 and 5.
 *
 * <p>No Spring. No I/O. No secrets.
 */
public final class ContributionValidator {

  private static final Set<String> CRYPTO =
      Set.of("BTC", "ETH", "USDT", "USDC", "BNB", "XRP", "ADA", "SOL", "DOGE", "TRX", "LTC");

  private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9.\\-=]{1,128}");

  private ContributionValidator() {}

  /** One coded rule failure. Codes map to 400 upstream unless noted. */
  public record Violation(String code, String field) {
    public Violation {
      Objects.requireNonNull(code, "code");
      Objects.requireNonNull(field, "field");
    }
  }

  /** Submit-time inputs for a new contribution, which always starts pending. */
  public record SubmitRequest(
      String currency,
      Long amountMinor,
      String categoryCurrency,
      Long minAmountMinor,
      Long maxAmountMinor,
      String idempotencyKey,
      String gatewayReference) {}

  /**
   * Returns true when a forward-only transition from {@code from} to {@code to} is allowed.
   *
   * @throws NullPointerException when either status is null
   */
  public static boolean canTransition(String from, String to) {
    Objects.requireNonNull(from, "from");
    Objects.requireNonNull(to, "to");
    String f = from.trim().toLowerCase();
    String t = to.trim().toLowerCase();
    return switch (f) {
      case "pending" -> t.equals("settled") || t.equals("failed");
      case "settled" -> t.equals("reversed");
      case "failed", "reversed" -> false;
      default -> false;
    };
  }

  /**
   * Validates a new contribution submission. Never throws for rule failures.
   *
   * @throws NullPointerException when request is null
   */
  public static List<Violation> validateSubmit(SubmitRequest request) {
    Objects.requireNonNull(request, "request");
    List<Violation> violations = new ArrayList<>();
    checkCurrency(request, violations);
    checkAmount(request, violations);
    checkIdempotencyKey(request.idempotencyKey(), violations);
    checkGatewayReference(request.gatewayReference(), violations);
    return List.copyOf(violations);
  }

  private static void checkCurrency(SubmitRequest request, List<Violation> out) {
    String currency = request.currency();
    if (currency == null || currency.isBlank()) {
      out.add(new Violation("CURRENCY_REQUIRED", "currency"));
      return;
    }
    String upper = CurrencyCodes.normalize(currency);
    if (CRYPTO.contains(upper)) {
      out.add(new Violation("CRYPTO_REJECTED", "currency"));
      return;
    }
    if (!CurrencyCodes.DECLARED.contains(upper)) {
      out.add(new Violation("CURRENCY_UNSUPPORTED", "currency"));
      return;
    }
    String category = request.categoryCurrency();
    if (category != null && !category.isBlank()
        && !CurrencyCodes.normalize(category).equals(upper)) {
      out.add(new Violation("CURRENCY_MISMATCH", "currency"));
      return;
    }
    if (!CurrencyCodes.ACCEPTED.contains(upper)) {
      out.add(new Violation("CURRENCY_UNSUPPORTED", "currency"));
    }
  }

  private static void checkAmount(SubmitRequest request, List<Violation> out) {
    Long amount = request.amountMinor();
    if (amount == null) {
      out.add(new Violation("AMOUNT_REQUIRED", "amountMinor"));
      return;
    }
    if (amount <= 0) {
      out.add(new Violation("AMOUNT_NOT_POSITIVE", "amountMinor"));
      return;
    }
    if (request.minAmountMinor() != null && amount < request.minAmountMinor()) {
      out.add(new Violation("AMOUNT_BELOW_MIN", "amountMinor"));
    }
    if (request.maxAmountMinor() != null && amount > request.maxAmountMinor()) {
      out.add(new Violation("AMOUNT_ABOVE_MAX", "amountMinor"));
    }
  }

  private static void checkIdempotencyKey(String key, List<Violation> out) {
    if (key == null || key.isEmpty()) {
      out.add(new Violation("IDEMPOTENCY_KEY_REQUIRED", "idempotencyKey"));
      return;
    }
    if (!TOKEN.matcher(key).matches()) {
      out.add(new Violation("IDEMPOTENCY_KEY_INVALID", "idempotencyKey"));
    }
  }

  private static void checkGatewayReference(String reference, List<Violation> out) {
    if (reference == null) {
      return;
    }
    if (!TOKEN.matcher(reference).matches()) {
      out.add(new Violation("GATEWAY_REFERENCE_INVALID", "gatewayReference"));
    }
  }
}
