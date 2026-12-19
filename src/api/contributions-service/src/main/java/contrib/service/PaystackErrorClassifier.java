package contrib.service;

import contrib.config.CurrencyUnsupportedException;
import contrib.config.ErrorHandler;
import contrib.domain.CurrencyCodes;
import java.util.Locale;
import org.springframework.web.client.HttpClientErrorException;

/** Maps a gateway 4xx reply to the coded domain failure. */
final class PaystackErrorClassifier {

  private PaystackErrorClassifier() {
  }

  /**
   * Currency rejections surface as 422 only when the sent currency is outside the
   * runtime allow-list; a 4xx on an accepted currency stays a validation failure.
   *
   * @param ex the gateway client error
   * @param currency the currency sent on the request, null when not currency-bearing
   * @return the coded failure to throw
   */
  static RuntimeException translate(HttpClientErrorException ex, String currency) {
    if (currency != null && !CurrencyCodes.isAccepted(currency)
        && mentionsCurrency(ex.getResponseBodyAsString())) {
      return new CurrencyUnsupportedException(currency);
    }
    return new ErrorHandler.ValidationFailedException("gateway");
  }

  private static boolean mentionsCurrency(String body) {
    return body != null && body.toLowerCase(Locale.ROOT).contains("currency");
  }
}
