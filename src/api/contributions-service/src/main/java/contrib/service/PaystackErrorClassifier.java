package contrib.service;

import contrib.config.CurrencyUnsupportedException;
import contrib.config.ErrorHandler;
import java.util.Locale;
import org.springframework.web.client.HttpClientErrorException;

/** Maps a gateway 4xx reply to the coded domain failure. */
final class PaystackErrorClassifier {

  private PaystackErrorClassifier() {
  }

  /**
   * Currency rejections surface as 422; every other 4xx stays a validation failure.
   *
   * @param ex the gateway client error
   * @param currency the currency sent on the request, null when not currency-bearing
   * @return the coded failure to throw
   */
  static RuntimeException translate(HttpClientErrorException ex, String currency) {
    if (currency != null && mentionsCurrency(ex.getResponseBodyAsString())) {
      return new CurrencyUnsupportedException(currency);
    }
    return new ErrorHandler.ValidationFailedException("gateway");
  }

  private static boolean mentionsCurrency(String body) {
    return body != null && body.toLowerCase(Locale.ROOT).contains("currency");
  }
}
