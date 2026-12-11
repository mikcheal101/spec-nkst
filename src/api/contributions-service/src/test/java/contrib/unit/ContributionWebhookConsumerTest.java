package contrib.unit;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import contrib.config.ErrorHandler;
import contrib.domain.Contribution;
import contrib.domain.PaymentReconciliation;
import contrib.messaging.ContributionWebhookConsumer;
import contrib.repository.ContributionRepository;
import contrib.repository.PaymentReconciliationRepository;
import contrib.service.PaystackClient;
import contrib.service.ReversalService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
/**
 * Unit tests for the Paystack webhook ingress: HMAC, parsing, filtering,
 * dedupe, matching, settlement, mismatch hold, unmatched, refund/reversal,
 * gateway failure, and async settlement on an inline executor. No Spring.
 */
class ContributionWebhookConsumerTest {

  private static final String SECRET = "test-webhook-secret";
  private static final long CHURCH = 7L;

  private ContributionRepository contributions;
  private PaymentReconciliationRepository reconciliations;
  private PaystackClient gateway;
  private EntityManager entities;
  private TypedQuery<Contribution> query;
  private ContributionWebhookConsumer consumer;

  @BeforeEach
  @SuppressWarnings("unchecked")
  void setUp() {
    contributions = mock(ContributionRepository.class);
    reconciliations = mock(PaymentReconciliationRepository.class);
    gateway = mock(PaystackClient.class);
    entities = mock(EntityManager.class);
    query = mock(TypedQuery.class);
    consumer = new ContributionWebhookConsumer(contributions, reconciliations);
    ReflectionTestUtils.setField(consumer, "webhookSecret", SECRET);
    ReflectionTestUtils.setField(consumer, "gateway", gateway);
    ReflectionTestUtils.setField(consumer, "entities", entities);
    ReflectionTestUtils.setField(consumer, "settler", inlineExecutor());
    when(entities.createQuery(anyString(), eq(Contribution.class))).thenReturn(query);
    when(query.setParameter(eq("reference"), anyString())).thenReturn(query);
    when(query.setMaxResults(1)).thenReturn(query);
    when(query.getResultList()).thenReturn(List.of());
    when(reconciliations.findByChurchIdAndGatewayEventId(any(), anyString()))
        .thenReturn(Optional.empty());
    when(gateway.verify(anyString(), any()))
        .thenReturn(new PaystackClient.Verification(true, 5000L, "NGN"));
    when(contributions.save(any())).thenAnswer(call -> call.getArgument(0));
  }

  @Test
  void receiveWebhookRejectsMissingOrBadSignature() {
    byte[] body = eventBody("charge.success", "ref-001", "evt-1", 5000L, "NGN");
    assertThrows(ErrorHandler.NoIdentityException.class, () -> consumer.receiveWebhook(null, body));
    assertThrows(ErrorHandler.NoIdentityException.class, () -> consumer.receiveWebhook("  ", body));
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> consumer.receiveWebhook("not-hex", body));
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> consumer.receiveWebhook("00".repeat(64), body));
    ReflectionTestUtils.setField(consumer, "webhookSecret", null);
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> consumer.receiveWebhook(sign(body), body));
    ReflectionTestUtils.setField(consumer, "webhookSecret", " ");
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> consumer.receiveWebhook(sign(body), body));
  }

  @Test
  void receiveWebhookRejectsMalformedBodyAndIgnoresUnrelatedEvents() {
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> receive("not json".getBytes(UTF_8)));
    byte[] noReference = "{\"event\":\"charge.success\",\"data\":{\"id\":1}}".getBytes(UTF_8);
    ErrorHandler.ValidationFailedException ex =
        assertThrows(ErrorHandler.ValidationFailedException.class, () -> receive(noReference));
    assertEquals("reference", ex.fieldName());
    ResponseEntity<Void> response =
        receive(eventBody("transfer.success", "ref-001", "evt-1", 5000L, "NGN"));
    assertEquals(200, response.getStatusCode().value());
    verify(entities, never()).createQuery(anyString(), any());
  }

  @Test
  void receiveWebhookSettlesConfirmedCharge() {
    Contribution pending = pending(5000L, "ref-001");
    when(query.getResultList()).thenReturn(List.of(pending));
    when(contributions.findByChurchId(CHURCH)).thenReturn(List.of(pending));
    receive(eventBody("charge.success", "ref-001", "evt-1", 5000L, "NGN"));
    assertEquals(Contribution.Status.SETTLED, pending.getStatus());
    ArgumentCaptor<PaymentReconciliation> saved = ArgumentCaptor.forClass(PaymentReconciliation.class);
    verify(reconciliations).save(saved.capture());
    assertEquals(PaymentReconciliation.MatchResult.MATCHED, saved.getValue().getMatchResult());
    verify(gateway).verify("ref-001", null);
  }

  @Test
  void receiveWebhookSkipsDuplicateAndUnresolvedEvents() {
    Contribution known = pending(5000L, "ref-001");
    when(query.getResultList()).thenReturn(List.of(known));
    when(reconciliations.findByChurchIdAndGatewayEventId(CHURCH, "evt-1"))
        .thenReturn(Optional.of(reconciliation("ref-001", "evt-1")));
    receive(eventBody("charge.success", "ref-001", "evt-1", 5000L, "NGN"));
    when(query.getResultList()).thenReturn(List.of());
    receive(eventBody("charge.success", "ref-404", "evt-2", 5000L, "NGN"));
    verify(contributions, never()).findByChurchId(any());
    verify(contributions, never()).save(any());
  }

  @Test
  void receiveWebhookStopsWhenGatewayDoesNotConfirm() {
    Contribution pending = pending(5000L, "ref-001");
    when(query.getResultList()).thenReturn(List.of(pending));
    when(contributions.findByChurchId(CHURCH)).thenReturn(List.of(pending));
    ReflectionTestUtils.setField(consumer, "gateway", null);
    receive(eventBody("charge.success", "ref-001", "evt-1", 5000L, "NGN"));
    ReflectionTestUtils.setField(consumer, "gateway", gateway);
    doThrow(new RuntimeException("down")).when(gateway).verify(anyString(), any());
    receive(eventBody("charge.success", "ref-001", "evt-2", 5000L, "NGN"));
    doReturn(new PaystackClient.Verification(false, 5000L, "NGN"))
        .when(gateway).verify(anyString(), any());
    receive(eventBody("charge.success", "ref-001", "evt-3", 5000L, "NGN"));
    verify(contributions, never()).save(any());
    assertEquals(Contribution.Status.PENDING, pending.getStatus());
    when(contributions.findByChurchId(CHURCH)).thenThrow(new RuntimeException("db down"));
    ResponseEntity<Void> response =
        receive(eventBody("charge.success", "ref-001", "evt-4", 5000L, "NGN"));
    assertEquals(200, response.getStatusCode().value());
    verify(contributions, never()).save(any());
  }

  @Test
  void receiveWebhookReversesSettledOnRefund() {
    Contribution settled = settled(5000L, "ref-001");
    when(query.getResultList()).thenReturn(List.of(settled));
    when(contributions.findByChurchId(CHURCH)).thenReturn(List.of(settled));
    receive(eventBody(ReversalService.REFUND_EVENT_NAME, "ref-001", "evt-r", 5000L, "NGN"));
    assertEquals(Contribution.Status.REVERSED, settled.getStatus());
    ArgumentCaptor<PaymentReconciliation> saved = ArgumentCaptor.forClass(PaymentReconciliation.class);
    verify(reconciliations).save(saved.capture());
    assertEquals(PaymentReconciliation.MatchResult.MATCHED, saved.getValue().getMatchResult());
    verify(gateway, never()).verify(anyString(), any());
  }

  @Test
  void receiveWebhookRefundEdgeCases() {
    Contribution other = settled(5000L, "ref-999");
    when(query.getResultList()).thenReturn(List.of(other));
    when(contributions.findByChurchId(CHURCH)).thenReturn(List.of(other));
    receive(eventBody(ReversalService.REFUND_EVENT_NAME, "ref-001", "evt-r", 5000L, "NGN"));
    verify(reconciliations, never()).save(any());
    assertEquals(Contribution.Status.SETTLED, other.getStatus());
    Contribution pending = pending(5000L, "ref-001");
    when(query.getResultList()).thenReturn(List.of(pending));
    when(contributions.findByChurchId(CHURCH)).thenReturn(List.of(pending));
    receive(eventBody(ReversalService.REFUND_EVENT_NAME, "ref-001", "evt-r2", 5000L, "NGN"));
    verify(contributions, never()).save(any());
  }

  @Test
  void receiveWebhookParsesRootPayloadWhenDataIsAbsent() {
    Contribution settled = settled(5000L, "ref-001");
    when(query.getResultList()).thenReturn(List.of(settled));
    when(contributions.findByChurchId(CHURCH)).thenReturn(List.of(settled));
    byte[] body = ("{\"event\":\"" + ReversalService.REFUND_EVENT_NAME
        + "\",\"reference\":\"ref-001\"}").getBytes(UTF_8);
    receive(body);
    assertEquals(Contribution.Status.REVERSED, settled.getStatus());
  }

  @Test
  void applyTransferRejectsNullsAndSkipsDuplicate() {
    assertThrows(NullPointerException.class,
        () -> consumer.applyTransfer(null, "evt", "ref", 1L, "NGN"));
    assertThrows(NullPointerException.class,
        () -> consumer.applyTransfer(CHURCH, null, "ref", 1L, "NGN"));
    assertThrows(NullPointerException.class,
        () -> consumer.applyTransfer(CHURCH, "evt", null, 1L, "NGN"));
    assertThrows(NullPointerException.class,
        () -> consumer.applyTransfer(CHURCH, "evt", "ref", 1L, null));
    when(reconciliations.findByChurchIdAndGatewayEventId(CHURCH, "evt-1"))
        .thenReturn(Optional.of(reconciliation("ref-001", "evt-1")));
    consumer.applyTransfer(CHURCH, "evt-1", "ref-001", 5000L, "NGN");
    verify(contributions, never()).findByChurchId(any());
  }

  @Test
  void applyTransferSettlesExactMatch() {
    Contribution pending = pending(5000L, "ref-001");
    when(contributions.findByChurchId(CHURCH)).thenReturn(List.of(pending));
    consumer.applyTransfer(CHURCH, "evt-1", "ref-001", 5000L, "ngn");
    assertEquals(Contribution.Status.SETTLED, pending.getStatus());
    ArgumentCaptor<PaymentReconciliation> saved = ArgumentCaptor.forClass(PaymentReconciliation.class);
    verify(reconciliations).save(saved.capture());
    assertEquals(PaymentReconciliation.MatchResult.MATCHED, saved.getValue().getMatchResult());
    verify(contributions).save(pending);
  }

  @Test
  void applyTransferHoldsMismatches() {
    Contribution other = pending(5000L, "ref-999");
    Contribution pending = pending(5000L, "ref-001");
    Contribution settled = settled(5000L, "ref-002");
    when(contributions.findByChurchId(CHURCH))
        .thenReturn(List.of(other, pending, settled));
    consumer.applyTransfer(CHURCH, "evt-1", "ref-001", 9999L, "NGN");
    consumer.applyTransfer(CHURCH, "evt-2", "ref-001", 5000L, "USD");
    consumer.applyTransfer(CHURCH, "evt-3", "ref-002", 5000L, "NGN");
    ArgumentCaptor<PaymentReconciliation> saved = ArgumentCaptor.forClass(PaymentReconciliation.class);
    verify(reconciliations, times(3)).save(saved.capture());
    assertTrue(saved.getAllValues().stream().allMatch(
        row -> row.getMatchResult() == PaymentReconciliation.MatchResult.MISMATCHED));
    verify(contributions, never()).save(any());
  }

  @Test
  void applyTransferRecordsUnmatchedReference() {
    when(contributions.findByChurchId(CHURCH)).thenReturn(List.of());
    consumer.applyTransfer(CHURCH, "evt-9", "ref-unknown", 5000L, "NGN");
    ArgumentCaptor<PaymentReconciliation> saved = ArgumentCaptor.forClass(PaymentReconciliation.class);
    verify(reconciliations).save(saved.capture());
    assertEquals(PaymentReconciliation.MatchResult.UNMATCHED, saved.getValue().getMatchResult());
    assertNull(saved.getValue().getContributionId());
  }

  private byte[] eventBody(String event, String reference, String id, long amount,
      String currency) {
    String data = "{\"reference\":\"" + reference + "\",\"amount\":" + amount
        + ",\"currency\":\"" + currency + "\",\"id\":\"" + id + "\"}";
    return ("{\"event\":\"" + event + "\",\"data\":" + data + "}").getBytes(UTF_8);
  }
  private ResponseEntity<Void> receive(byte[] body) {
    return consumer.receiveWebhook(sign(body), body);
  }

  private String sign(byte[] body) {
    try {
      Mac mac = Mac.getInstance("HmacSHA512");
      mac.init(new SecretKeySpec(SECRET.getBytes(UTF_8), "HmacSHA512"));
      return HexFormat.of().formatHex(mac.doFinal(body));
    } catch (Exception ex) {
      throw new IllegalStateException(ex);
    }
  }

  private Contribution pending(long amountMinor, String reference) {
    return new Contribution(CHURCH, 3L, 9L, amountMinor, Contribution.Currency.NGN,
        "key-" + reference, reference);
  }

  private Contribution settled(long amountMinor, String reference) {
    Contribution contribution = pending(amountMinor, reference);
    contribution.transitionTo(Contribution.Status.SETTLED);
    return contribution;
  }

  private PaymentReconciliation reconciliation(String reference, String eventId) {
    Instant now = Instant.now();
    return new PaymentReconciliation(CHURCH, 1L, reference, eventId,
        PaymentReconciliation.MatchResult.MATCHED, null, now, now);
  }

  private ExecutorService inlineExecutor() {
    ExecutorService executor = mock(ExecutorService.class);
    doAnswer(call -> { call.<Runnable>getArgument(0).run(); return null; })
        .when(executor).execute(any());
    return executor;
  }
}
