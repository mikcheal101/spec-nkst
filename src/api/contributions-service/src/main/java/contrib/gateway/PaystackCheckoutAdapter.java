package contrib.gateway;

import contrib.domain.CurrencyCodes;
import contrib.service.PaystackClient;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * Paystack checkout adapter (T059).
 *
 * <p>Implements {@link CheckoutGateway} over {@link PaystackClient}. The
 * Paystack secret key stays inside the client on the server: this adapter
 * forwards no credential to callers and returns no raw gateway payload.
 */
@Component
public class PaystackCheckoutAdapter implements CheckoutGateway {

  private final PaystackClient paystack;

  public PaystackCheckoutAdapter(PaystackClient paystack) {
    this.paystack = Objects.requireNonNull(paystack, "paystack");
  }

  @Override
  public boolean supports(String currency) {
    return "NGN".equals(CurrencyCodes.normalize(currency));
  }

  @Override
  public PaystackClient.InitializeResult initialize(String email, long amountMinor,
      String currency, String reference, Map<String, String> metadata, String correlationId) {
    return paystack.initialize(email, amountMinor, currency, reference, metadata, correlationId);
  }

  @Override
  public PaystackClient.Verification verify(String reference, String correlationId) {
    return paystack.verify(reference, correlationId);
  }
}
