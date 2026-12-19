package contrib.service;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import contrib.config.CurrencyUnsupportedException;
import contrib.config.ErrorHandler;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

// A gateway 4xx mentioning currency becomes the coded 422; all else stays 400.
class PaystackErrorClassifierTest {

  private static HttpClientErrorException clientError(String body) {
    return HttpClientErrorException.create(HttpStatus.BAD_REQUEST, "bad request",
        HttpHeaders.EMPTY, body.getBytes(UTF_8), UTF_8);
  }

  @Test
  void currencyRejectionMapsToCodedUnsupported() {
    CurrencyUnsupportedException mapped = assertInstanceOf(CurrencyUnsupportedException.class,
        PaystackErrorClassifier.translate(clientError(
            "{\"message\":\"Currency not supported by merchant\"}"), "gbp"));

    assertEquals("GBP", mapped.currency());
    assertEquals("currency", mapped.fieldName());
  }

  @Test
  void ngnCurrencyMentionStaysValidationFailure() {
    ErrorHandler.ValidationFailedException mapped = assertInstanceOf(
        ErrorHandler.ValidationFailedException.class,
        PaystackErrorClassifier.translate(clientError(
            "{\"message\":\"currency conversion failed\"}"), "NGN"));

    assertEquals("gateway", mapped.fieldName());
  }

  @Test
  void otherClientErrorStaysValidationFailure() {
    ErrorHandler.ValidationFailedException mapped = assertInstanceOf(
        ErrorHandler.ValidationFailedException.class,
        PaystackErrorClassifier.translate(clientError("{\"message\":\"bad email\"}"), "NGN"));

    assertEquals("gateway", mapped.fieldName());
  }

  @Test
  void nullCurrencyOrBodyStaysValidationFailure() {
    assertInstanceOf(ErrorHandler.ValidationFailedException.class,
        PaystackErrorClassifier.translate(clientError("currency missing"), null));
    assertInstanceOf(ErrorHandler.ValidationFailedException.class,
        PaystackErrorClassifier.translate(clientError(""), "NGN"));
  }
}
