package contrib.service;

import contrib.config.CurrencyUnsupportedException;
import contrib.config.ErrorHandler;
import contrib.gateway.CheckoutGateway;
import java.util.Map;

/** Maps checkout gateway calls to coded faults for the contribution flow. */
final class CheckoutClient {

  private final CheckoutGateway gateway;

  CheckoutClient(CheckoutGateway gateway) {
    this.gateway = gateway;
  }

  /** Initializes one checkout after the capability gate, returning its URL. */
  String initialize(String email, long amountMinor, String currency, String reference,
      String correlationId) {
    if (!gateway.supports(currency)) {
      throw new CurrencyUnsupportedException(currency);
    }
    try {
      return gateway.initialize(email, amountMinor, currency, reference, Map.of(),
          correlationId).authorizationUrl();
    } catch (ErrorHandler.ValidationFailedException ex) {
      throw ex;
    } catch (RuntimeException ex) {
      throw new ErrorHandler.RetryableFaultException();
    }
  }

  /** Verifies one reference with the same fault mapping as initialize. */
  PaystackClient.Verification verify(String reference, String correlationId) {
    try {
      return gateway.verify(reference, correlationId);
    } catch (ErrorHandler.ValidationFailedException ex) {
      throw ex;
    } catch (RuntimeException ex) {
      throw new ErrorHandler.RetryableFaultException();
    }
  }
}
