package ledger.messaging;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.util.Objects;
import ledger.config.ErrorHandler;
import ledger.repository.AuditEventRepository;
import ledger.service.AuditAppendService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

/**
 * Kafka ingress consumer for the audit ledger.
 * Applies the same global idempotency key check as the sync path
 * before append, then delegates storage to AuditAppendService.
 * Redaction-safe: logs carry outcome codes and correlation only.
 */
@Component
public final class AuditEventConsumer {

  private static final Logger LOG = LoggerFactory.getLogger(AuditEventConsumer.class);

  private final AuditAppendService appends;
  private final AuditEventRepository events;
  private final ObjectMapper mapper;

  public AuditEventConsumer(AuditAppendService appends, AuditEventRepository events, ObjectMapper mapper) {
    this.appends = Objects.requireNonNull(appends, "appends");
    this.events = Objects.requireNonNull(events, "events");
    this.mapper = Objects.requireNonNull(mapper, "mapper");
  }

  /**
   * Consumes one ingress record. Invalid records ack without append.
   * Retryable faults rethrow for container retry. Duplicates ack.
   *
   * @param record the ingress record, never null
   * @param acknowledgment the offset handle, may be null in tests
   */
  @KafkaListener(
      topics = "${ledger.kafka.ingress-topic:audit-ledger-ingest}",
      groupId = "${spring.kafka.consumer.group-id:audit-ledger-service-group}")
  public void consume(ConsumerRecord<String, JsonNode> record, Acknowledgment acknowledgment) {
    if (record == null || record.value() == null) {
      LOG.warn("code=VALIDATION_FAILED field=body");
      ack(acknowledgment);
      return;
    }
    String key = keyOf(record);
    if (key == null) {
      LOG.warn("code=VALIDATION_FAILED field=idempotencyKey");
      ack(acknowledgment);
      return;
    }
    try {
      if (events.findByIdempotencyKey(key).isPresent()) {
        ackDuplicate(record, acknowledgment);
        return;
      }
      AuditAppendService.AppendOutcome outcome = appends.append(record.value(), key, producerOf(record));
      LOG.info("code=INGESTED duplicate={} correlation={}", outcome.duplicate(), correlationOf(record.value()));
      ack(acknowledgment);
    } catch (ErrorHandler.ValidationFailedException | ErrorHandler.EventIdConflictException ex) {
      LOG.warn("code=VALIDATION_FAILED correlation={}", correlationOf(record.value()));
      ack(acknowledgment);
    } catch (ErrorHandler.KeyConflictException ex) {
      ackDuplicate(record, acknowledgment);
    } catch (DataIntegrityViolationException ex) {
      handleStorageRace(key, record, acknowledgment, ex);
    }
  }

  /**
   * Ingests one parsed body. Test seam without Kafka types.
   *
   * @param body the event body, never null
   * @param key the global idempotency key, never null
   * @param subject the producer identity fallback, may be null
   * @return append outcome with duplicate flag
   */
  public AuditAppendService.AppendOutcome ingest(JsonNode body, String key, String subject) {
    if (body == null || body.isNull()) {
      throw new ErrorHandler.ValidationFailedException("body");
    }
    String trimmed = key == null ? null : key.trim();
    if (trimmed == null || trimmed.isEmpty()) {
      throw new ErrorHandler.ValidationFailedException("Idempotency-Key");
    }
    if (events.findByIdempotencyKey(trimmed).isPresent()) {
      JsonNode prior = mapper.createObjectNode();
      return new AuditAppendService.AppendOutcome(prior, true);
    }
    return appends.append(body, trimmed, subject);
  }

  private String keyOf(ConsumerRecord<String, JsonNode> record) {
    if (record.key() != null && !record.key().isBlank()) {
      return record.key().trim();
    }
    JsonNode node = record.value().path("idempotency_key");
    if (node.isTextual() && !node.asText().isBlank()) {
      return node.asText().trim();
    }
    return null;
  }

  private String producerOf(ConsumerRecord<String, JsonNode> record) {
    JsonNode node = record.value().path("producer");
    if (node.isTextual() && !node.asText().isBlank()) {
      return node.asText().trim();
    }
    return null;
  }

  private String correlationOf(JsonNode body) {
    JsonNode node = body.path("correlation_id");
    if (node.isTextual() && !node.asText().isBlank()) {
      return node.asText().trim();
    }
    return "unknown";
  }

  private void ack(Acknowledgment acknowledgment) {
    if (acknowledgment != null) {
      acknowledgment.acknowledge();
    }
  }

  private void ackDuplicate(ConsumerRecord<String, JsonNode> record, Acknowledgment acknowledgment) {
    LOG.info("code=DUPLICATE_SKIPPED correlation={}", correlationOf(record.value()));
    ack(acknowledgment);
  }

  private void handleStorageRace(String key, ConsumerRecord<String, JsonNode> record,
      Acknowledgment acknowledgment, DataIntegrityViolationException ex) {
    if (events.findByIdempotencyKey(key).isPresent()) {
      ackDuplicate(record, acknowledgment);
    } else {
      throw ex;
    }
  }
}
