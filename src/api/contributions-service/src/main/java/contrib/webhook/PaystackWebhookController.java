package contrib.webhook;

import contrib.messaging.ContributionWebhookConsumer;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Signed Paystack webhook ingress (T061, FR-023, FR-027, FR-029).
 *
 * <p>The HMAC signature is verified over the raw body before anything is
 * parsed or settled. A forged or unsigned delivery is 401 with zero state
 * change and never reaches gateway verification. A valid delivery is
 * acknowledged fast and settled asynchronously by
 * {@link ContributionWebhookConsumer}, which matches one gateway event to
 * one intent, settles or fails it, and keeps an amount mismatch pending for
 * review. The webhook secret stays server-side.
 */
@RestController
public class PaystackWebhookController {

  static final String SIGNATURE_HEADER = "X-Paystack-Signature";

  private final ContributionWebhookConsumer consumer;

  public PaystackWebhookController(ContributionWebhookConsumer consumer) {
    this.consumer = consumer;
  }

  @PostMapping("/internal/webhooks/paystack")
  public ResponseEntity<Void> receive(
      @RequestHeader(value = SIGNATURE_HEADER, required = false) String signature,
      @RequestBody byte[] rawBody) {
    return consumer.receiveWebhook(signature, rawBody);
  }
}
