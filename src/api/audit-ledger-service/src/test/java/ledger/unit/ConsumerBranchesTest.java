package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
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
import org.springframework.kafka.support.Acknowledgment;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

// Branch-gap closure for AuditEventConsumer (021-audit-log-ledger).
// Covers only arms missed by AuditEventConsumerTest per JaCoCo:
// consume null-record, ingest NullNode/null-key, keyOf blank payload key,
// producerOf textual arms, correlationOf blank arm, ack null arm.
// Plain JUnit 5 + Mockito: no Spring context, no broker, no Docker.
@ExtendWith(MockitoExtension.class)
class ConsumerBranchesTest {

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
  void consumeNullRecordAcksWithoutAppend() {
    consumer.consume(null, acknowledgment);

    verify(appends, never()).append(any(JsonNode.class), anyString(), any());
    verify(acknowledgment).acknowledge();
  }

  @Test
  void consumeWithNullAckStillAppends() {
    ObjectNode body = mapper.createObjectNode();
    body.put("correlation_id", "corr-null-ack");
    when(events.findByIdempotencyKey("k-null-ack")).thenReturn(Optional.empty());
    when(appends.append(eq(body), eq("k-null-ack"), any()))
        .thenReturn(new AuditAppendService.AppendOutcome(body, false));

    consumer.consume(record("k-null-ack", body), null);

    verify(appends).append(eq(body), eq("k-null-ack"), any());
  }

  @Test
  void ingestRejectsNullNodeBody() {
    assertThrows(
        ErrorHandler.ValidationFailedException.class,
        () -> consumer.ingest(mapper.nullNode(), "k", "s"));
    verify(appends, never()).append(any(JsonNode.class), anyString(), any());
  }

  @Test
  void ingestRejectsNullKey() {
    ObjectNode body = mapper.createObjectNode();

    assertThrows(
        ErrorHandler.ValidationFailedException.class, () -> consumer.ingest(body, null, "s"));
    verify(appends, never()).append(any(JsonNode.class), anyString(), any());
  }

  @Test
  void consumeAcksBlankPayloadKeyWithoutAppend() {
    ObjectNode body = mapper.createObjectNode();
    body.put("idempotency_key", "   ");

    consumer.consume(record(null, body), acknowledgment);

    verify(appends, never()).append(any(JsonNode.class), anyString(), any());
    verify(acknowledgment).acknowledge();
  }

  @Test
  void consumeTrimsProducerIdentity() {
    ObjectNode body = mapper.createObjectNode();
    body.put("producer", "  svc-a  ");
    when(events.findByIdempotencyKey("k-prod")).thenReturn(Optional.empty());
    when(appends.append(eq(body), eq("k-prod"), eq("svc-a")))
        .thenReturn(new AuditAppendService.AppendOutcome(body, false));

    consumer.consume(record("k-prod", body), acknowledgment);

    verify(appends).append(eq(body), eq("k-prod"), eq("svc-a"));
    verify(acknowledgment).acknowledge();
  }

  @Test
  void consumeBlankProducerPassesNullSubject() {
    ObjectNode body = mapper.createObjectNode();
    body.put("producer", "   ");
    when(events.findByIdempotencyKey("k-blank-prod")).thenReturn(Optional.empty());
    when(appends.append(eq(body), eq("k-blank-prod"), isNull()))
        .thenReturn(new AuditAppendService.AppendOutcome(body, false));

    consumer.consume(record("k-blank-prod", body), acknowledgment);

    verify(appends).append(eq(body), eq("k-blank-prod"), isNull());
    verify(acknowledgment).acknowledge();
  }

  @Test
  void consumeDuplicateWithBlankCorrelationAcks() {
    ObjectNode body = mapper.createObjectNode();
    body.put("correlation_id", "   ");
    when(events.findByIdempotencyKey("dup-blank-corr"))
        .thenReturn(Optional.of(mock(AuditEvent.class)));

    consumer.consume(record("dup-blank-corr", body), acknowledgment);

    verify(appends, never()).append(any(JsonNode.class), anyString(), any());
    verify(acknowledgment).acknowledge();
  }

  private static ConsumerRecord<String, JsonNode> record(String key, JsonNode value) {
    return new ConsumerRecord<>(TOPIC, 0, 0L, key, value);
  }
}
