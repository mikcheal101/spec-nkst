package contrib.gateway;

import contrib.service.PaystackClient;
import java.util.Map;

/**
 * Checkout port for one payment intent (T059, FR-023).
 *
 * <p>Exposes only the two gateway operations the contribution flow needs:
 * initialize a hosted checkout and verify one reference. Credentials and raw
 * gateway payloads never cross this boundary.
 */
public interface CheckoutGateway {

  /** Reports whether this checkout can carry the currency. Defaults to unrestricted. */
  default boolean supports(String currency) {
    return true;
  }

  /**
   * Initializes one checkout.
   *
   * @param email payer email, never null
   * @param amountMinor positive minor-unit amount
   * @param currency settlement currency, never null
   * @param reference server-generated payment reference, never null
   * @param metadata non-secret gateway metadata, never null
   * @param correlationId caller correlation, never a credential
   * @return the authorization URL and gateway reference
   */
  PaystackClient.InitializeResult initialize(String email, long amountMinor, String currency,
      String reference, Map<String, String> metadata, String correlationId);

  /**
   * Verifies one reference with the gateway.
   *
   * @param reference the payment reference, never null
   * @param correlationId caller correlation, never a credential
   * @return the gateway verification
   */
  PaystackClient.Verification verify(String reference, String correlationId);
}
