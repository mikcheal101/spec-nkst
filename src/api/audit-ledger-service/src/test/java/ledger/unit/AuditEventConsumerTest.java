package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import ledger.config.ErrorHandler;
import ledger.domain.AuditEvent;
import ledger.messaging.AuditEventConsumer;
import ledger.repository.AuditEventRepository;
import ledger.service.AuditAppendService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.support.Acknowledgment;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

// Focused unit test for the Kafka ingress consumer (021-audit-log-ledger).
// Exercises the ingest(JsonNode,key,subject) seam plus the consume() key
// resolution, duplicate skip, ack-on-invalid, and retry propagation paths.
// Plain JUnit 5 + Mockito: no Spring context, no Kafka broker, no Docker.
@ExtendWith(MockitoExtension.class)
class AuditEventConsumerTest {

  private static final String TOPIC = "audit-ledger-ingest";

  @Mock
  private AuditAppendService appends;

  @Mock
  private AuditEventRepository events;

  @Mock
  private Acknowledgment acknowledgment;

  private final ObjectMapper mapper = new ObjectMapper();

  private AuditEventConsumer consumer;

  @BeforeEach
  void setUp() {
    consumer = new AuditEventConsumer(appends, events, mapper);
  }

  @Test
  void consumeAppendsWithRecordKey() {
    ObjectNode body = mapper.createObjectNode();
    body.put("correlation_id", "corr-1");
    ConsumerRecord<String, JsonNode> record = record("record-key", body);
    when(events.findByIdempotencyKey("record-key")).thenReturn(Optional.empty());
    AuditAppendService.AppendOutcome outcome =
        new AuditAppendService.AppendOutcome(body, false);
    when(appends.append(eq(body), eq("record-key"), any())).thenReturn(outcome);

    consumer.consume(record, acknowledgment);

    verify(appends).append(eq(body), eq("record-key"), any());
    verify(acknowledgment).acknowledge();
  }

  @Test
  void consumeFallsBackToPayloadIdempotencyKey() {
    ObjectNode body = mapper.createObjectNode();
    body.put("idempotency_key", "payload-key");
    ConsumerRecord<String, JsonNode> record = record(null, body);
    when(events.findByIdempotencyKey("payload-key")).thenReturn(Optional.empty());
    AuditAppendService.AppendOutcome outcome =
        new AuditAppendService.AppendOutcome(body, false);
    when(appends.append(eq(body), eq("payload-key"), any())).thenReturn(outcome);

    consumer.consume(record, acknowledgment);

    verify(appends).append(eq(body), eq("payload-key"), any());
    verify(acknowledgment).acknowledge();
  }

  @Test
  void consumeSkipsDuplicateWithoutAppend() {
    ObjectNode body = mapper.createObjectNode();
    body.put("idempotency_key", "dup-key");
    when(events.findByIdempotencyKey("dup-key"))
        .thenReturn(Optional.of(mock(AuditEvent.class)));

    consumer.consume(record(null, body), acknowledgment);

    verify(appends, never()).append(any(JsonNode.class), anyString(), any());
    verify(acknowledgment).acknowledge();
  }

  @Test
  void consumeAcksNullValueWithoutAppend() {
    consumer.consume(record("k", null), acknowledgment);

    verify(appends, never()).append(any(JsonNode.class), anyString(), any());
    verify(acknowledgment).acknowledge();
  }

  @Test
  void consumeAcksMissingKeyWithoutAppend() {
    ObjectNode body = mapper.createObjectNode();
    body.put("correlation_id", "corr-2");

    consumer.consume(record("  ", body), acknowledgment);

    verify(appends, never()).append(any(JsonNode.class), anyString(), any());
    verify(acknowledgment).acknowledge();
  }

  @Test
  void consumeAcksOnValidationFailure() {
    ObjectNode body = mapper.createObjectNode();
    body.put("idempotency_key", "bad-key");
    when(events.findByIdempotencyKey("bad-key")).thenReturn(Optional.empty());
    when(appends.append(eq(body), eq("bad-key"), any()))
        .thenThrow(new ErrorHandler.ValidationFailedException("body"));

    consumer.consume(record(null, body), acknowledgment);

    verify(acknowledgment).acknowledge();
  }

  @Test
  void consumeAcksOnEventIdConflict() {
    ObjectNode body = mapper.createObjectNode();
    when(events.findByIdempotencyKey("record-key")).thenReturn(Optional.empty());
    when(appends.append(eq(body), eq("record-key"), any()))
        .thenThrow(new ErrorHandler.EventIdConflictException());

    consumer.consume(record("record-key", body), acknowledgment);

    verify(acknowledgment).acknowledge();
  }

  @Test
  void consumeAcksOnKeyConflict() {
    ObjectNode body = mapper.createObjectNode();
    when(events.findByIdempotencyKey("record-key")).thenReturn(Optional.empty());
    when(appends.append(eq(body), eq("record-key"), any()))
        .thenThrow(new ErrorHandler.KeyConflictException());

    consumer.consume(record("record-key", body), acknowledgment);

    verify(acknowledgment).acknowledge();
  }

  @Test
  void consumeAcksOnUniqueViolationWhenKeyNowStored() {
    ObjectNode body = mapper.createObjectNode();
    when(events.findByIdempotencyKey("record-key"))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(mock(AuditEvent.class)));
    when(appends.append(eq(body), eq("record-key"), any()))
        .thenThrow(new DataIntegrityViolationException("conflict"));

    consumer.consume(record("record-key", body), acknowledgment);

    verify(acknowledgment).acknowledge();
  }

  @Test
  void consumeRethrowsUniqueViolationWhenKeyStillAbsent() {
    ObjectNode body = mapper.createObjectNode();
    when(events.findByIdempotencyKey("record-key")).thenReturn(Optional.empty());
    when(appends.append(eq(body), eq("record-key"), any()))
        .thenThrow(new DataIntegrityViolationException("conflict"));

    assertThrows(
        DataIntegrityViolationException.class,
        () -> consumer.consume(record("record-key", body), acknowledgment));
    verify(acknowledgment, never()).acknowledge();
  }

  @Test
  void consumePropagatesRetryableFaultWithoutAck() {
    ObjectNode body = mapper.createObjectNode();
    when(events.findByIdempotencyKey("record-key")).thenReturn(Optional.empty());
    when(appends.append(eq(body), eq("record-key"), any()))
        .thenThrow(new ErrorHandler.RetryableFaultException());

    assertThrows(
        ErrorHandler.RetryableFaultException.class,
        () -> consumer.consume(record("record-key", body), acknowledgment));
    verify(acknowledgment, never()).acknowledge();
  }

  @Test
  void ingestAppendsViaService() {
    ObjectNode body = mapper.createObjectNode();
    body.put("correlation_id", "corr-3");
    when(events.findByIdempotencyKey("key-1")).thenReturn(Optional.empty());
    AuditAppendService.AppendOutcome outcome =
        new AuditAppendService.AppendOutcome(body, false);
    when(appends.append(body, "key-1", "member-service")).thenReturn(outcome);

    AuditAppendService.AppendOutcome result = consumer.ingest(body, "key-1", "member-service");

    assertEquals(outcome, result);
    assertFalse(result.duplicate());
    verify(appends).append(body, "key-1", "member-service");
  }

  @Test
  void ingestTrimsKeyBeforeAppend() {
    ObjectNode body = mapper.createObjectNode();
    when(events.findByIdempotencyKey("key-1")).thenReturn(Optional.empty());
    AuditAppendService.AppendOutcome outcome =
        new AuditAppendService.AppendOutcome(body, false);
    when(appends.append(body, "key-1", "svc")).thenReturn(outcome);

    AuditAppendService.AppendOutcome result = consumer.ingest(body, "  key-1  ", "svc");

    assertFalse(result.duplicate());
    verify(appends).append(body, "key-1", "svc");
  }

  @Test
  void ingestDuplicateReturnsOriginalWithoutServiceCall() {
    ObjectNode body = mapper.createObjectNode();
    when(events.findByIdempotencyKey("dup")).thenReturn(Optional.of(mock(AuditEvent.class)));

    AuditAppendService.AppendOutcome result = consumer.ingest(body, "dup", "svc");

    assertTrue(result.duplicate());
    verify(appends, never()).append(any(JsonNode.class), anyString(), any());
  }

  @Test
  void ingestRejectsNullBodyAndBlankKey() {
    ObjectNode body = mapper.createObjectNode();

    assertThrows(
        ErrorHandler.ValidationFailedException.class, () -> consumer.ingest(null, "k", "s"));
    assertThrows(
        ErrorHandler.ValidationFailedException.class, () -> consumer.ingest(body, "  ", "s"));
    verify(appends, never()).append(any(JsonNode.class), anyString(), any());
  }

  private static ConsumerRecord<String, JsonNode> record(String key, JsonNode value) {
    return new ConsumerRecord<>(TOPIC, 0, 0L, key, value);
  }
}
