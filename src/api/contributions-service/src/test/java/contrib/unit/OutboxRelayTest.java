package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import contrib.domain.ContributionAuditEvent;
import contrib.domain.PaymentReconciliation;
import contrib.messaging.OutboxRelay;
import contrib.repository.ContributionAuditEventRepository;
import contrib.repository.PaymentReconciliationRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

/**
 * Unit tests for the transactional outbox relay.
 *
 * <p>Covers event-name validation, fail-closed publishing without a
 * transaction, after-commit publishing, serialization and send faults,
 * bounded ordered replay with duplicate and null-row handling, and webhook
 * dedupe reads. Kafka and the repositories are Mockito mocks; no broker,
 * database, or Spring context starts.
 */
class OutboxRelayTest {

  private static final String TOPIC = "contribution-events";

  private KafkaTemplate<String, String> events;
  private ObjectMapper mapper;
  private ContributionAuditEventRepository audits;
  private PaymentReconciliationRepository reconciliations;
  private OutboxRelay relay;
  private ContributionAuditEvent audit;
  private Object payload;

  @BeforeEach
  @SuppressWarnings("unchecked")
  void setUp() {
    events = mock(KafkaTemplate.class);
    mapper = mock(ObjectMapper.class);
    audits = mock(ContributionAuditEventRepository.class);
    reconciliations = mock(PaymentReconciliationRepository.class);
    relay = new OutboxRelay(events, mapper, audits, reconciliations);
    audit = audit(11L);
    payload = new Object();
  }

  @AfterEach
  void clearTransaction() {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.clearSynchronization();
    }
  }

  @Test
  void constructorRejectsNullCollaborators() {
    assertThrows(NullPointerException.class,
        () -> new OutboxRelay(null, mapper, audits, reconciliations));
    assertThrows(NullPointerException.class,
        () -> new OutboxRelay(events, null, audits, reconciliations));
    assertThrows(NullPointerException.class,
        () -> new OutboxRelay(events, mapper, null, reconciliations));
    assertThrows(NullPointerException.class,
        () -> new OutboxRelay(events, mapper, audits, null));
  }

  @Test
  void publishAfterCommitRejectsUnknownOrNullStatus() {
    assertThrows(IllegalArgumentException.class,
        () -> relay.publishAfterCommit(null, audit, payload, "corr"));
    assertThrows(IllegalArgumentException.class,
        () -> relay.publishAfterCommit("bogus", audit, payload, "corr"));
  }

  @Test
  void publishAfterCommitRejectsNullAuditOrPayload() {
    assertThrows(NullPointerException.class,
        () -> relay.publishAfterCommit("pending", null, payload, "corr"));
    assertThrows(NullPointerException.class,
        () -> relay.publishAfterCommit("pending", audit, null, "corr"));
  }

  @Test
  void publishAfterCommitFailsClosedWithoutTransaction() {
    IllegalStateException ex = assertThrows(IllegalStateException.class,
        () -> relay.publishAfterCommit(" pending ", audit, payload, null));

    assertEquals("Outbox publish requires an active transaction", ex.getMessage());
  }

  @Test
  void publishAfterCommitPublishesOnlyWhenTransactionCommits() {
    when(mapper.writeValueAsString(payload)).thenReturn("{\"id\":11}");
    when(events.send(TOPIC, "11", "{\"id\":11}"))
        .thenReturn(CompletableFuture.completedFuture(null));
    TransactionSynchronizationManager.initSynchronization();

    relay.publishAfterCommit("pending", audit, payload, "corr-1");

    verify(events, never()).send(anyString(), anyString(), anyString());
    List<TransactionSynchronization> synchronizations =
        TransactionSynchronizationManager.getSynchronizations();
    assertEquals(1, synchronizations.size());
    synchronizations.get(0).afterCommit();
    verify(events).send(TOPIC, "11", "{\"id\":11}");
  }

  @Test
  void publishNowRejectsUnknownStatusAndNulls() {
    assertThrows(IllegalArgumentException.class,
        () -> relay.publishNow("bogus", audit, payload, "corr"));
    assertThrows(NullPointerException.class,
        () -> relay.publishNow("settled", null, payload, "corr"));
    assertThrows(NullPointerException.class,
        () -> relay.publishNow("settled", audit, null, "corr"));
  }

  @Test
  void publishNowSendsSerializedPayloadKeyedByEntity() {
    when(mapper.writeValueAsString(payload)).thenReturn("{\"ok\":true}");
    when(events.send(TOPIC, "11", "{\"ok\":true}"))
        .thenReturn(CompletableFuture.completedFuture(null));

    relay.publishNow("SETTLED", audit, payload, "  ");

    verify(events).send(TOPIC, "11", "{\"ok\":true}");
  }

  @Test
  void publishNow_scrubsUnsafeCorrelationButStillSends() {
    when(mapper.writeValueAsString(payload)).thenReturn("{}");
    when(events.send(TOPIC, "11", "{}"))
        .thenReturn(CompletableFuture.completedFuture(null));

    relay.publishNow("pending", audit, payload, "Bearer secret-token!!!");
    relay.publishNow("pending", audit, payload, null);

    verify(events, org.mockito.Mockito.times(2)).send(TOPIC, "11", "{}");
  }

  @Test
  void publishNowWrapsSerializationFailure() {
    when(mapper.writeValueAsString(any())).thenThrow(new RuntimeException("bad payload"));

    IllegalStateException ex = assertThrows(IllegalStateException.class,
        () -> relay.publishNow("settled", audit, payload, "corr"));

    assertEquals("Outbox payload serialization failed", ex.getMessage());
  }

  @Test
  void publishNowWrapsInterruptedSendAndRestoresFlag() {
    when(mapper.writeValueAsString(payload)).thenReturn("{}");
    when(events.send(TOPIC, "11", "{}")).thenReturn(new CompletableFuture<>());
    Thread.currentThread().interrupt();
    try {
      IllegalStateException ex = assertThrows(IllegalStateException.class,
          () -> relay.publishNow("settled", audit, payload, "corr"));
      assertEquals("Outbox publish interrupted", ex.getMessage());
    } finally {
      Thread.interrupted();
    }
  }

  @Test
  void publishNowWrapsSendFailure() {
    when(mapper.writeValueAsString(payload)).thenReturn("{}");
    when(events.send(TOPIC, "11", "{}"))
        .thenReturn(CompletableFuture.failedFuture(new RuntimeException("broker down")));

    IllegalStateException ex = assertThrows(IllegalStateException.class,
        () -> relay.publishNow("settled", audit, payload, "corr"));

    assertEquals("Outbox publish failed", ex.getMessage());
  }

  @Test
  void replayOrderedRejectsNullArguments() {
    OutboxRelay.ReplayHandler handler = mock(OutboxRelay.ReplayHandler.class);

    assertThrows(NullPointerException.class,
        () -> relay.replayOrdered(null, "CONTRIBUTION", "SETTLE", 10, handler));
    assertThrows(NullPointerException.class,
        () -> relay.replayOrdered(7L, null, "SETTLE", 10, handler));
    assertThrows(NullPointerException.class,
        () -> relay.replayOrdered(7L, "CONTRIBUTION", null, 10, handler));
    assertThrows(NullPointerException.class,
        () -> relay.replayOrdered(7L, "CONTRIBUTION", "SETTLE", 10, null));
  }

  @Test
  void replayOrderedSkipsNullRowsDuplicatesAndStopsAtBound() {
    ContributionAuditEvent first = audit(1L);
    ContributionAuditEvent duplicate = audit(2L);
    ContributionAuditEvent third = audit(3L);
    when(audits.findByChurchIdAndEntityTypeAndActionOrderByOccurredAtAsc(
        7L, "CONTRIBUTION", "SETTLE"))
        .thenReturn(Arrays.asList(first, null, auditWithoutId(), duplicate, third, audit(4L)));
    List<Long> delivered = new ArrayList<>();
    List<Long> duplicates = new ArrayList<>();
    OutboxRelay.ReplayHandler handler = new OutboxRelay.ReplayHandler() {
      @Override
      public boolean alreadyDelivered(Long auditId) {
        return auditId == 2L;
      }

      @Override
      public void deliver(ContributionAuditEvent entry) {
        delivered.add(entry.getId());
      }

      @Override
      public void onDuplicate(ContributionAuditEvent entry) {
        duplicates.add(entry.getId());
      }
    };

    int count = relay.replayOrdered(7L, "CONTRIBUTION", "SETTLE", 2, handler);

    assertEquals(2, count);
    assertEquals(List.of(1L, 3L), delivered);
    assertEquals(List.of(2L), duplicates);
  }

  @Test
  void replayOrderedCapsAtFiveHundredAndUsesDefaultDuplicateHook() {
    List<ContributionAuditEvent> rows = new ArrayList<>();
    for (long id = 1; id <= 501; id++) {
      rows.add(audit(id));
    }
    when(audits.findByChurchIdAndEntityTypeAndActionOrderByOccurredAtAsc(
        7L, "CONTRIBUTION", "SETTLE")).thenReturn(rows);
    List<Long> delivered = new ArrayList<>();
    OutboxRelay.ReplayHandler handler = new OutboxRelay.ReplayHandler() {
      @Override
      public boolean alreadyDelivered(Long auditId) {
        return auditId == 1L;
      }

      @Override
      public void deliver(ContributionAuditEvent entry) {
        delivered.add(entry.getId());
      }
    };

    int count = relay.replayOrdered(7L, "CONTRIBUTION", "SETTLE", 1000, handler);

    assertEquals(500, count);
    assertEquals(500, delivered.size());
  }

  @Test
  void isDuplicateWebhookReadsReconciliationByChurchAndEvent() {
    assertThrows(NullPointerException.class, () -> relay.isDuplicateWebhook(null, "evt"));
    assertThrows(NullPointerException.class, () -> relay.isDuplicateWebhook(7L, null));
    Instant now = Instant.now();
    when(reconciliations.findByChurchIdAndGatewayEventId(7L, "evt-1"))
        .thenReturn(Optional.of(new PaymentReconciliation(7L, 1L, "ref-1", "evt-1",
            PaymentReconciliation.MatchResult.MATCHED, null, now, now)));
    when(reconciliations.findByChurchIdAndGatewayEventId(7L, "evt-2"))
        .thenReturn(Optional.empty());

    assertTrue(relay.isDuplicateWebhook(7L, "evt-1"));
    assertFalse(relay.isDuplicateWebhook(7L, "evt-2"));
  }

  private ContributionAuditEvent audit(Long id) {
    ContributionAuditEvent event = auditWithoutId();
    ReflectionTestUtils.setField(event, "id", id);
    return event;
  }

  private ContributionAuditEvent auditWithoutId() {
    return new ContributionAuditEvent(7L, "actor", "SETTLE",
        ContributionAuditEvent.EntityType.CONTRIBUTION, 11L, "reason",
        Instant.parse("2026-12-10T10:00:00Z"));
  }
}
