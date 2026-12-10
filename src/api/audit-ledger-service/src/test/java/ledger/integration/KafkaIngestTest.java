package ledger.integration;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import ledger.domain.AuditEvent;
import ledger.repository.AuditEventRepository;
import ledger.service.AuditAppendService;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// T024 [US2]: Verifies FR-014 and FR-015 over async messaging.
// It sends one role update twice with the same Kafka key.
// The Service must store one Audit Event and return the original identifier.
// The append path below matches the path AuditEventConsumer (T028) must use.
@Testcontainers
class KafkaIngestTest {

  static final ObjectMapper MAPPER = new ObjectMapper();
  static final String PRODUCER = "admin-service";
  static final String TOPIC_PREFIX = "audit.events.ingest-";

  @Container
  static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka-native:3.8.0");

  @Test
  void duplicateRoleUpdateStoresOneRecordAndReturnsOriginalIdentifier() throws Exception {
    String topic = TOPIC_PREFIX + UUID.randomUUID();
    String key = "role-update-" + UUID.randomUUID();
    String firstId = UUID.randomUUID().toString();
    String retryId = UUID.randomUUID().toString();
    sendPair(topic, key, roleUpdateJson(firstId, key), key, roleUpdateJson(retryId, key));
    List<ConsumerRecord<String, String>> records = consumeTwo(topic);
    assertEquals(key, records.get(0).key());
    assertEquals(key, records.get(1).key());
    MemoryAuditEvents store = new MemoryAuditEvents();
    AuditAppendService service = new AuditAppendService(store);
    service.init();
    AuditAppendService.AppendOutcome first = append(service, records.get(0));
    AuditAppendService.AppendOutcome retry = append(service, records.get(1));
    assertFalse(first.duplicate());
    assertTrue(retry.duplicate());
    String originalId = first.payload().path("event_id").asText();
    assertEquals(firstId, originalId);
    assertEquals(originalId, retry.payload().path("event_id").asText());
    assertEquals(1, store.storedCount());
    AuditEvent stored = store.findByIdempotencyKey(key).orElseThrow();
    assertEquals(UUID.fromString(originalId), stored.getEventId());
    assertEquals("role.update", stored.getAction());
    assertEquals(first.payload().path("event_hash").asText(), stored.getEventHash());
  }

  @Test
  void distinctKeysStoreDistinctRecords() throws Exception {
    String topic = TOPIC_PREFIX + UUID.randomUUID();
    String firstKey = "role-update-" + UUID.randomUUID();
    String secondKey = "role-update-" + UUID.randomUUID();
    sendPair(topic, firstKey, roleUpdateJson(UUID.randomUUID().toString(), firstKey),
        secondKey, roleUpdateJson(UUID.randomUUID().toString(), secondKey));
    List<ConsumerRecord<String, String>> records = consumeTwo(topic);
    MemoryAuditEvents store = new MemoryAuditEvents();
    AuditAppendService service = new AuditAppendService(store);
    service.init();
    AuditAppendService.AppendOutcome first = append(service, records.get(0));
    AuditAppendService.AppendOutcome second = append(service, records.get(1));
    assertFalse(first.duplicate());
    assertFalse(second.duplicate());
    assertEquals(2, store.storedCount());
  }

  static AuditAppendService.AppendOutcome append(AuditAppendService service,
      ConsumerRecord<String, String> record) throws Exception {
    return service.append(MAPPER.readTree(record.value()), record.key(), PRODUCER);
  }

  static void sendPair(String topic, String firstKey, String firstValue,
      String secondKey, String secondValue) throws Exception {
    Map<String, Object> props = new HashMap<>();
    props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
    props.put(ProducerConfig.ACKS_CONFIG, "all");
    props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
    props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
    try (KafkaProducer<String, String> producer = new KafkaProducer<>(props)) {
      producer.send(new ProducerRecord<>(topic, firstKey, firstValue)).get();
      producer.send(new ProducerRecord<>(topic, secondKey, secondValue)).get();
    }
  }

  static List<ConsumerRecord<String, String>> consumeTwo(String topic) {
    Map<String, Object> props = new HashMap<>();
    props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
    props.put(ConsumerConfig.GROUP_ID_CONFIG, "kafka-ingest-test-" + UUID.randomUUID());
    props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
    props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
    props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
    List<ConsumerRecord<String, String>> found = new ArrayList<>();
    long deadline = System.currentTimeMillis() + 30000;
    try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
      consumer.subscribe(List.of(topic));
      while (found.size() < 2 && System.currentTimeMillis() < deadline) {
        ConsumerRecords<String, String> batch = consumer.poll(Duration.ofMillis(500));
        batch.forEach(found::add);
      }
    }
    assertEquals(2, found.size(), "broker must deliver both role updates");
    return found;
  }

  static String roleUpdateJson(String eventId, String key) {
    ObjectNode body = MAPPER.createObjectNode();
    body.put("event_id", eventId);
    body.put("producer", PRODUCER);
    body.put("event_type", "role.update");
    body.put("event_schema_version", 1);
    body.put("actor_id", "admin-1");
    body.put("actor_role", "SUPER_ADMIN");
    body.put("actor_scope", "church:7");
    body.put("church_id", 7);
    body.put("target_type", "ROLE");
    body.put("target_id", "role-editor");
    body.put("category", "ROLE");
    body.put("action", "role.update");
    body.put("source_service", PRODUCER);
    body.put("correlation_id", UUID.randomUUID().toString());
    body.put("outcome", "SUCCESS");
    body.put("occurred_at", Instant.now().toString());
    body.put("idempotency_key", key);
    ObjectNode payload = body.putObject("payload");
    payload.putObject("before").put("role", "viewer");
    payload.putObject("after").put("role", "editor");
    return body.toString();
  }

  // In-memory insert-only store. It mirrors the repository contract.
  // It keeps the test on the real service idempotency check.
  static final class MemoryAuditEvents implements AuditEventRepository {
    private final AtomicLong sequence = new AtomicLong();
    private final Map<Long, AuditEvent> rows = new ConcurrentHashMap<>();
    private final Map<UUID, AuditEvent> byId = new ConcurrentHashMap<>();
    private final Map<String, AuditEvent> byKey = new ConcurrentHashMap<>();

    @Override
    public <entityType extends AuditEvent> entityType save(entityType entity) {
      rows.put(sequence.incrementAndGet(), entity);
      byId.put(entity.getEventId(), entity);
      byKey.put(entity.getIdempotencyKey(), entity);
      return entity;
    }

    @Override
    public Optional<AuditEvent> findById(Long ledgerSequence) {
      return rows.values().stream()
          .filter(row -> ledgerSequence != null && ledgerSequence.equals(row.getLedgerSequence()))
          .findFirst();
    }

    @Override
    public Optional<AuditEvent> findByEventId(UUID eventId) {
      return Optional.ofNullable(byId.get(eventId));
    }

    @Override
    public Optional<AuditEvent> findByIdempotencyKey(String idempotencyKey) {
      return Optional.ofNullable(byKey.get(idempotencyKey));
    }

    @Override
    public Optional<AuditEvent> findTopByOrderByLedgerSequenceDesc() {
      return rows.entrySet().stream().max(Map.Entry.comparingByKey())
          .map(Map.Entry::getValue);
    }

    int storedCount() {
      return rows.size();
    }
  }
}
