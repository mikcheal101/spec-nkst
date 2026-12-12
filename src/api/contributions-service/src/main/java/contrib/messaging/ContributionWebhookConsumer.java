package contrib.messaging;

import contrib.config.ErrorHandler;
import contrib.domain.Contribution;
import contrib.domain.PaymentReconciliation;
import contrib.repository.ContributionRepository;
import contrib.repository.PaymentReconciliationRepository;
import contrib.service.PaystackClient;
import contrib.service.ReversalService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Paystack webhook ingress: HMAC first, 200 fast, async settle. Amount/currency reconcile in applyTransfer. */
@RestController
public class ContributionWebhookConsumer {
  private static final Logger LOG = LoggerFactory.getLogger(ContributionWebhookConsumer.class);
  private static final String SIGNATURE_HEADER = "X-Paystack-Signature";
  private static final String CHARGE_SUCCESS = "charge.success";
  private final ContributionRepository contributions;
  private final PaymentReconciliationRepository reconciliations;
  private final ObjectMapper mapper = new ObjectMapper();
  private final ExecutorService settler = Executors.newFixedThreadPool(4, Thread.ofPlatform().daemon().name("webhook-settle-", 0).factory());
  @PersistenceContext private EntityManager entities;
  @Autowired(required = false) private PaystackClient gateway;
  @Value("${paystack.webhook-secret:}") private String webhookSecret;
  public ContributionWebhookConsumer(ContributionRepository contributions, PaymentReconciliationRepository reconciliations) {
    this.contributions = Objects.requireNonNull(contributions, "contributions");
    this.reconciliations = Objects.requireNonNull(reconciliations, "reconciliations");
  }
  @PostMapping("/internal/webhooks/paystack")
  public ResponseEntity<Void> receiveWebhook(@RequestHeader(value = SIGNATURE_HEADER, required = false) String signature, @RequestBody byte[] rawBody) {
    verifySignature(signature, rawBody);
    WebhookEvent event = parseEvent(rawBody);
    if (shouldProcess(event)) {
      CompletableFuture.runAsync(() -> settleAsync(event), settler);
    }
    return ResponseEntity.ok().build();
  }
  public void applyTransfer(Long churchId, String gatewayEventId, String gatewayReference, long amountMinor, String currency) {
    Objects.requireNonNull(churchId, "churchId");
    Objects.requireNonNull(gatewayEventId, "gatewayEventId");
    Objects.requireNonNull(gatewayReference, "gatewayReference");
    Objects.requireNonNull(currency, "currency");
    if (isDuplicate(churchId, gatewayEventId)) {
      LOG.info("code=DUPLICATE_SKIPPED church={}", churchId);
      return;
    }
    for (Contribution candidate : contributions.findByChurchId(churchId)) {
      if (matches(candidate, gatewayReference, amountMinor, currency)) {
        settleMatched(candidate, churchId, gatewayEventId, gatewayReference);
        return;
      }
      if (gatewayReference.equals(candidate.getGatewayReference())) {
        holdForReview(candidate, churchId, gatewayEventId, gatewayReference);
        return;
      }
    }
    recordUnmatched(churchId, gatewayEventId, gatewayReference);
  }
  protected boolean shouldProcess(WebhookEvent event) {
    return CHARGE_SUCCESS.equals(event.name()) || ReversalService.REFUND_EVENT_NAME.equals(event.name());
  }
  protected boolean isDuplicate(Long churchId, String gatewayEventId) {
    return reconciliations.findByChurchIdAndGatewayEventId(churchId, gatewayEventId).isPresent();
  }
  protected boolean matches(Contribution candidate, String gatewayReference, long amountMinor, String currency) {
    return candidate.getStatus() == Contribution.Status.PENDING && gatewayReference.equals(candidate.getGatewayReference()) && candidate.getAmountMinor() == amountMinor && candidate.getCurrency().name().equalsIgnoreCase(currency);
  }
  protected void settleMatched(Contribution contribution, Long churchId, String gatewayEventId, String gatewayReference) {
    contribution.transitionTo(Contribution.Status.SETTLED);
    contributions.save(contribution);
    Instant now = Instant.now();
    reconciliations.save(new PaymentReconciliation(churchId, contribution.getId(), gatewayReference, gatewayEventId, PaymentReconciliation.MatchResult.MATCHED, null, now, now));
    LOG.info("code=SETTLED church={}", churchId);
  }
  protected void holdForReview(Contribution contribution, Long churchId, String gatewayEventId, String gatewayReference) {
    Instant now = Instant.now();
    reconciliations.save(new PaymentReconciliation(churchId, contribution.getId(), gatewayReference, gatewayEventId, PaymentReconciliation.MatchResult.MISMATCHED, null, now, now));
    LOG.warn("code=MISMATCH_HOLD church={}", churchId);
  }
  protected void recordUnmatched(Long churchId, String gatewayEventId, String gatewayReference) {
    Instant now = Instant.now();
    reconciliations.save(new PaymentReconciliation(churchId, null, gatewayReference, gatewayEventId, PaymentReconciliation.MatchResult.UNMATCHED, null, now, now));
    LOG.warn("code=UNMATCHED church={}", churchId);
  }
  protected boolean confirmedByGateway(WebhookEvent event) {
    // Success-only: amount/currency reconcile in applyTransfer, which holds mismatches for review.
    if (gateway == null) {
      LOG.warn("code=VERIFY_FAILED");
      return false;
    }
    try {
      return gateway.verify(event.reference(), null).success();
    } catch (RuntimeException ex) {
      LOG.warn("code=VERIFY_FAILED");
      return false;
    }
  }
  private void settleAsync(WebhookEvent event) {
    try {
      Long churchId = resolveChurch(event.reference());
      if (churchId == null) {
        LOG.warn("code=UNMATCHED");
        return;
      }
      if (isDuplicate(churchId, event.eventId())) {
        LOG.info("code=DUPLICATE_SKIPPED church={}", churchId);
        return;
      }
      if (ReversalService.REFUND_EVENT_NAME.equals(event.name())) {
        settleRefund(event, churchId);
        return;
      }
      if (!confirmedByGateway(event)) {
        LOG.warn("code=VERIFY_FAILED church={}", churchId);
        return;
      }
      applyTransfer(churchId, event.eventId(), event.reference(), event.amount(), event.currency());
    } catch (Exception ex) {
      LOG.warn("code=SETTLE_DEFERRED");
    }
  }
  private void settleRefund(WebhookEvent event, Long churchId) {
    for (Contribution candidate : contributions.findByChurchId(churchId)) {
      if (event.reference().equals(candidate.getGatewayReference())) {
        if (ReversalService.applyRefund(candidate, event.name()).isPresent()) {
          contributions.save(candidate);
          reconciliations.save(new PaymentReconciliation(churchId, candidate.getId(), event.reference(), event.eventId(), PaymentReconciliation.MatchResult.MATCHED, null, Instant.now(), Instant.now()));
          LOG.info("code=REVERSED church={}", churchId);
        }
        return;
      }
    }
  }
  private Long resolveChurch(String reference) {
    List<Contribution> found = entities.createQuery("SELECT c FROM Contribution c WHERE c.gatewayReference = :reference ORDER BY c.id ASC", Contribution.class).setParameter("reference", reference).setMaxResults(1).getResultList();
    return found.isEmpty() ? null : found.get(0).getChurchId();
  }
  private void verifySignature(String signature, byte[] rawBody) {
    if (webhookSecret == null || webhookSecret.isBlank() || signature == null || signature.isBlank()) {
      throw new ErrorHandler.NoIdentityException();
    }
    byte[] provided;
    try {
      provided = HexFormat.of().parseHex(signature.trim());
    } catch (IllegalArgumentException ex) { throw new ErrorHandler.NoIdentityException(); }
    byte[] expected = hmacSha512(rawBody, webhookSecret);
    if (!MessageDigest.isEqual(expected, provided)) {
      throw new ErrorHandler.NoIdentityException();
    }
  }
  private byte[] hmacSha512(byte[] rawBody, String secret) {
    try {
      Mac mac = Mac.getInstance("HmacSHA512");
      mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
      return mac.doFinal(rawBody);
    } catch (Exception ex) { throw new IllegalStateException("Webhook HMAC unavailable", ex); }
  }
  private WebhookEvent parseEvent(byte[] rawBody) {
    JsonNode root = readJson(rawBody);
    JsonNode body = root.path("data").isObject() ? root.path("data") : root;
    String reference = body.path("reference").asText("").trim();
    if (reference.isEmpty()) throw new ErrorHandler.ValidationFailedException("reference");
    String rawId = body.path("id").asText("");
    String eventId = rawId.isBlank() ? reference : rawId;
    return new WebhookEvent(root.path("event").asText(""), eventId, reference, body.path("amount").asLong(0), body.path("currency").asText("").trim());
  }
  private JsonNode readJson(byte[] rawBody) {
    try {
      return mapper.readTree(rawBody);
    } catch (Exception ex) { throw new ErrorHandler.ValidationFailedException("body"); }
  }
  record WebhookEvent(String name, String eventId, String reference, long amount, String currency) {}
}
