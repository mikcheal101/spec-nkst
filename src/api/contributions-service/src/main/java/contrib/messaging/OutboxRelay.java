package contrib.messaging;

import contrib.config.ExceptionScrubber;
import contrib.domain.ContributionAuditEvent;
import contrib.repository.ContributionAuditEventRepository;
import contrib.repository.PaymentReconciliationRepository;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

/**
 * Transactional outbox relay for contribution lifecycle events.
 * Publishes after commit only. Ordered replay of audit outbox rows.
 * Payloads serialize with the shared mapper. No manual JSON building.
 * Event names match the contribution-events schema status enum.
 */
@Component
public class OutboxRelay {

  static final String TOPIC = "contribution-events";

  private static final Set<String> EVENTS = Set.of("pending", "settled", "reversed", "failed");

  private static final Logger LOG = LoggerFactory.getLogger(OutboxRelay.class);

  private final KafkaTemplate<String, String> events;
  private final ObjectMapper mapper;
  private final ContributionAuditEventRepository audits;
  private final PaymentReconciliationRepository reconciliations;

  public OutboxRelay(KafkaTemplate<String, String> events, ObjectMapper mapper,
      ContributionAuditEventRepository audits,
      PaymentReconciliationRepository reconciliations) {
    this.events = Objects.requireNonNull(events, "events");
    this.mapper = Objects.requireNonNull(mapper, "mapper");
    this.audits = Objects.requireNonNull(audits, "audits");
    this.reconciliations = Objects.requireNonNull(reconciliations, "reconciliations");
  }

  /**
   * Registers after-commit publish for one lifecycle event.
   * Never publishes before commit. Fails closed without a transaction.
   */
  public void publishAfterCommit(String status, ContributionAuditEvent audit,
      Object payload, String correlationId) {
    requireEvent(status);
    Objects.requireNonNull(audit, "audit");
    Objects.requireNonNull(payload, "payload");
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      LOG.warn("OUTBOX_NO_TRANSACTION correlation={}", safe(correlationId));
      throw new IllegalStateException("Outbox publish requires an active transaction");
    }
    TransactionSynchronizationManager.registerSynchronization(
        afterCommit(status, audit, payload, correlationId));
  }

  /**
   * Serializes and sends one event now. Failures throw for rollback
   * or replay compensation. Nothing is swallowed.
   */
  public void publishNow(String status, ContributionAuditEvent audit,
      Object payload, String correlationId) {
    requireEvent(status);
    Objects.requireNonNull(audit, "audit");
    Objects.requireNonNull(payload, "payload");
    String body = serialize(payload);
    String key = String.valueOf(audit.getEntityId());
    try {
      events.send(TOPIC, key, body).get();
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Outbox publish interrupted", ex);
    } catch (Exception ex) {
      throw new IllegalStateException("Outbox publish failed", ex);
    }
    LOG.info("OUTBOX_PUBLISHED status={} correlation={}", status, safe(correlationId));
  }

  /**
   * Replays unpublished audit rows in recorded order, bounded to 500.
   * The handler decides duplicates and redelivers the payload.
   */
  public int replayOrdered(Long churchId, String entityType, String action,
      int limit, ReplayHandler handler) {
    Objects.requireNonNull(churchId, "churchId");
    Objects.requireNonNull(entityType, "entityType");
    Objects.requireNonNull(action, "action");
    Objects.requireNonNull(handler, "handler");
    int bound = Math.max(1, Math.min(limit, 500));
    List<ContributionAuditEvent> rows =
        audits.findByChurchIdAndEntityTypeAndActionOrderByOccurredAtAsc(
            churchId, entityType, action);
    int delivered = 0;
    for (ContributionAuditEvent row : rows) {
      if (delivered >= bound || row == null || row.getId() == null) {
        continue;
      }
      if (handler.alreadyDelivered(row.getId())) {
        handler.onDuplicate(row);
        continue;
      }
      handler.deliver(row);
      delivered++;
    }
    return delivered;
  }

  /**
   * Reports true when this church already handled the gateway event.
   * Webhook dedupe: the first delivery wins.
   */
  public boolean isDuplicateWebhook(Long churchId, String gatewayEventId) {
    Objects.requireNonNull(churchId, "churchId");
    Objects.requireNonNull(gatewayEventId, "gatewayEventId");
    return reconciliations.findByChurchIdAndGatewayEventId(churchId, gatewayEventId).isPresent();
  }

  private TransactionSynchronization afterCommit(String status,
      ContributionAuditEvent audit, Object payload, String correlationId) {
    return new TransactionSynchronization() {
      @Override
      public void afterCommit() {
        publishNow(status, audit, payload, correlationId);
      }
    };
  }

  private String serialize(Object payload) {
    try {
      return mapper.writeValueAsString(payload);
    } catch (Exception ex) {
      throw new IllegalStateException("Outbox payload serialization failed", ex);
    }
  }

  private void requireEvent(String status) {
    if (status == null || !EVENTS.contains(status.trim().toLowerCase())) {
      throw new IllegalArgumentException("status must be pending, settled, reversed, or failed");
    }
  }

  // Logs only scrubbed correlation ids: header-only values that hold
  // token shapes or illegal characters collapse to unknown downstream.
  private String safe(String correlationId) {
    return ExceptionScrubber.safeCorrelationId(correlationId);
  }

  /** Ordered redelivery target for one audit row. */
  public interface ReplayHandler {
    boolean alreadyDelivered(Long auditId);

    void deliver(ContributionAuditEvent entry);

    default void onDuplicate(ContributionAuditEvent entry) {
    }
  }
}
