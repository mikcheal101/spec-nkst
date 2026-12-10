package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import ledger.messaging.OutboxRelay;
import ledger.messaging.OutboxRelay.FallbackEntry;
import ledger.messaging.OutboxRelay.FallbackSource;
import ledger.messaging.OutboxRelay.ReplayHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronizationUtils;

// Unit test for the outbox relay fail-closed and replay rules.
// No Spring context here: without an active transaction synchronization,
// publishAfterCommit must fail closed instead of sending early.
@SuppressWarnings("unchecked")
class OutboxRelayTest {

  private KafkaTemplate<String, String> signals;

  private OutboxRelay relay;

  @BeforeEach
  void setUp() {
    signals = mock(KafkaTemplate.class);
    relay = new OutboxRelay(signals);
  }

  @Test
  void publishAfterCommitRejectsNullKey() {
    assertThrows(IllegalArgumentException.class,
        () -> relay.publishAfterCommit(null, "corr-1"));
    verifyNoInteractions(signals);
  }

  @Test
  void publishAfterCommitRejectsBlankKey() {
    assertThrows(IllegalArgumentException.class,
        () -> relay.publishAfterCommit("   ", "corr-1"));
    verifyNoInteractions(signals);
  }

  @Test
  void sendSignalRejectsBlankKey() {
    assertThrows(IllegalArgumentException.class,
        () -> relay.sendSignal("", "corr-1"));
    verifyNoInteractions(signals);
  }

  @Test
  void publishAfterCommitWithoutTransactionFailsClosed() {
    assertThrows(IllegalStateException.class,
        () -> relay.publishAfterCommit("key-1", "corr-1"));

    verifyNoInteractions(signals);
  }

  @Test
  void publishAfterCommitFiresOnCommit() {
    TransactionSynchronizationManager.initSynchronization();
    try {
      relay.publishAfterCommit("key-tx", "corr-tx");

      verifyNoInteractions(signals);
      TransactionSynchronizationUtils.triggerAfterCommit();

      verify(signals, times(1)).send(eq("audit-ledger-replay-signal"), eq("key-tx"), eq("corr-tx"));
    } finally {
      TransactionSynchronizationManager.clearSynchronization();
    }
  }

  @Test
  void publishAfterCommitSilentOnRollback() {
    TransactionSynchronizationManager.initSynchronization();
    try {
      relay.publishAfterCommit("key-rb", "corr-rb");

      TransactionSynchronizationUtils.triggerAfterCompletion(
          TransactionSynchronization.STATUS_ROLLED_BACK);

      verifyNoInteractions(signals);
    } finally {
      TransactionSynchronizationManager.clearSynchronization();
    }
  }

  @Test
  void sendSignalPublishesRoutingKeyOnly() {
    relay.sendSignal("key-2", "corr-2");

    verify(signals, times(1)).send(eq("audit-ledger-replay-signal"), eq("key-2"), eq("corr-2"));
  }

  @Test
  void replayOrderedDeliversInOrderSkippingDuplicates() {
    List<FallbackEntry> rows = List.of(
        new FallbackEntry("b1", "k1", "c1"),
        new FallbackEntry("b2", "k2", "c2"),
        new FallbackEntry("b3", "k3", "c3"));
    FakeSource source = new FakeSource(rows);
    FakeHandler handler = new FakeHandler(Set.of("k2"));

    int delivered = relay.replayOrdered(source, handler, 100);

    assertEquals(2, delivered);
    assertEquals(List.of("k1", "k3"), handler.deliveredKeys());
    assertEquals(1, handler.duplicates().size());
    assertEquals("k2", handler.duplicates().get(0).idempotencyKey());
    verify(signals, times(1)).send(eq("audit-ledger-replay-signal"), eq("k1"), eq("c1"));
    verify(signals, times(1)).send(eq("audit-ledger-replay-signal"), eq("k3"), eq("c3"));
    verify(signals, times(2))
        .send(eq("audit-ledger-replay-signal"), org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString());
  }

  @Test
  void replayOrderedSkipsNullEntriesWithoutSignal() {
    List<FallbackEntry> rows = new ArrayList<>();
    rows.add(null);
    rows.add(new FallbackEntry("b1", null, "c1"));
    rows.add(new FallbackEntry("b2", "k9", "c9"));
    FakeHandler handler = new FakeHandler(Set.of());

    int delivered = relay.replayOrdered(new FakeSource(rows), handler, 100);

    assertEquals(1, delivered);
    assertEquals(List.of("k9"), handler.deliveredKeys());
    verify(signals, times(1)).send(eq("audit-ledger-replay-signal"), eq("k9"), eq("c9"));
  }

  @Test
  void replayOrderedEmptySourceReturnsZero() {
    FakeHandler handler = new FakeHandler(Set.of());

    int delivered = relay.replayOrdered(new FakeSource(List.of()), handler, 100);

    assertEquals(0, delivered);
    assertTrue(handler.deliveredKeys().isEmpty());
    assertTrue(handler.duplicates().isEmpty());
    verifyNoInteractions(signals);
  }

  @Test
  void replayOrderedClampsLowLimitToOne() {
    FakeSource source = new FakeSource(List.of());

    relay.replayOrdered(source, new FakeHandler(Set.of()), 0);

    assertEquals(1, source.lastBound());
  }

  @Test
  void replayOrderedClampsNegativeLimitToOne() {
    FakeSource source = new FakeSource(List.of());

    relay.replayOrdered(source, new FakeHandler(Set.of()), -25);

    assertEquals(1, source.lastBound());
  }

  @Test
  void replayOrderedClampsHighLimitToFiveHundred() {
    FakeSource source = new FakeSource(List.of());

    relay.replayOrdered(source, new FakeHandler(Set.of()), 10_000);

    assertEquals(500, source.lastBound());
  }

  @Test
  void replayOrderedPassesThroughInRangeLimit() {
    FakeSource source = new FakeSource(List.of());

    relay.replayOrdered(source, new FakeHandler(Set.of()), 42);

    assertEquals(42, source.lastBound());
  }

  private static final class FakeSource implements FallbackSource {
    private final List<FallbackEntry> rows;
    private int lastBound = -1;

    FakeSource(List<FallbackEntry> rows) {
      this.rows = rows;
    }

    int lastBound() {
      return lastBound;
    }

    @Override
    public List<FallbackEntry> readOrdered(int limit) {
      lastBound = limit;
      return rows;
    }
  }

  private static final class FakeHandler implements ReplayHandler {
    private final Set<String> stored;
    private final List<String> deliveredKeys = new ArrayList<>();
    private final List<FallbackEntry> duplicates = new ArrayList<>();

    FakeHandler(Set<String> stored) {
      this.stored = new HashSet<>(stored);
    }

    List<String> deliveredKeys() {
      return deliveredKeys;
    }

    List<FallbackEntry> duplicates() {
      return duplicates;
    }

    @Override
    public boolean alreadyStored(String idempotencyKey) {
      return stored.contains(idempotencyKey);
    }

    @Override
    public void deliver(FallbackEntry entry) {
      deliveredKeys.add(entry.idempotencyKey());
    }

    @Override
    public void onDuplicate(FallbackEntry entry) {
      duplicates.add(entry);
    }
  }
}
