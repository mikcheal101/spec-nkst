package contrib.config;

import java.util.Locale;

/**
 * Coded 422: the selected payment channel cannot carry the requested currency.
 *
 * <p>Extends the validation failure so existing call sites rethrow it
 * unchanged, while {@link ErrorHandler} maps it to
 * {@code CURRENCY_UNSUPPORTED} instead of the generic 400.
 */
public class CurrencyUnsupportedException extends ErrorHandler.ValidationFailedException {

  /** Safe reply text: names the policy, never the caller or gateway payload. */
  public static final String SAFE_MESSAGE =
      "Payment channel does not support the requested currency.";

  private final String currency;

  public CurrencyUnsupportedException(String currency) {
    super("currency");
    this.currency = currency == null ? null : currency.trim().toUpperCase(Locale.ROOT);
  }

  public String currency() {
    return currency;
  }
}
