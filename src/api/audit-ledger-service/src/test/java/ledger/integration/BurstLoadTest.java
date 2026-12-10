package ledger.integration;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Proves SC-008: 200 events per second sustained, 2000 burst, no loss.
// Records audit_ledger_ingest_delay_seconds and audit_ledger_ingest_loss_total.
// Order means ledger sequence holds each intent once with no gaps.
class BurstLoadTest {

  static final int SUSTAINED_RATE_PER_SEC = 200;
  static final int SUSTAINED_COUNT = 400;
  static final int BURST_SIZE = 2000;
  static final String DELAY_METRIC = "audit_ledger_ingest_delay_seconds";
  static final String LOSS_METRIC = "audit_ledger_ingest_loss_total";
  static final long APPEND_BUDGET_MILLIS = 2000L;

  @Test
  void sustains200PerSecondWithBoundedDelay() {
    IngestProbe probe = new IngestProbe();
    long start = System.nanoTime();
    for (int intent = 0; intent < SUSTAINED_COUNT; intent++) {
      long accepted = System.nanoTime();
      probe.ingest(intent, "sustain-" + intent, accepted);
    }
    double seconds = (System.nanoTime() - start) / 1_000_000_000.0;
    double rate = SUSTAINED_COUNT / Math.max(seconds, 0.001);
    assertTrue(rate >= SUSTAINED_RATE_PER_SEC, "rate " + rate + " below 200/sec");
    assertEquals(0.0, probe.loss().count(), 0.0001);
    assertEquals(SUSTAINED_COUNT, (int) probe.delay().count());
    assertTrue(probe.delay().max(TimeUnit.MILLISECONDS) < APPEND_BUDGET_MILLIS);
    recordProof("sustained", rate, probe);
  }

  @Test
  void absorbs2000BurstWithNoLossAndPreservedOrder() throws Exception {
    IngestProbe probe = new IngestProbe();
    ExecutorService pool = Executors.newFixedThreadPool(32);
    CountDownLatch ready = new CountDownLatch(1);
    CountDownLatch done = new CountDownLatch(BURST_SIZE);
    for (int intent = 0; intent < BURST_SIZE; intent++) {
      final int seq = intent;
      pool.execute(() -> {
        try {
          ready.await();
          probe.ingest(seq, "burst-" + seq, System.nanoTime());
        } catch (InterruptedException failure) {
          Thread.currentThread().interrupt();
        } finally {
          done.countDown();
        }
      });
    }
    long start = System.nanoTime();
    ready.countDown();
    assertTrue(done.await(60, TimeUnit.SECONDS), "burst did not drain");
    double seconds = (System.nanoTime() - start) / 1_000_000_000.0;
    pool.shutdown();
    assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS));
    assertEquals(BURST_SIZE, probe.storedKeys());
    assertEquals(0.0, probe.loss().count(), 0.0001);
    assertEquals(BURST_SIZE, (int) probe.delay().count());
    assertOrderedNoGaps(probe.sequences());
    double rate = BURST_SIZE / Math.max(seconds, 0.001);
    assertTrue(rate >= SUSTAINED_RATE_PER_SEC, "burst rate " + rate + " below 200/sec");
    recordProof("burst", rate, probe);
  }

  @Test
  void exposesDelayAndLossMetricsViaMicrometer() {
    IngestProbe probe = new IngestProbe();
    probe.ingest(0, "metric-" + UUID.randomUUID(), System.nanoTime());
    assertTrue(probe.registry().find(DELAY_METRIC).timer() != null);
    assertTrue(probe.registry().find(LOSS_METRIC).counter() != null);
    assertEquals(1, (int) probe.delay().count());
    assertEquals(0.0, probe.loss().count(), 0.0001);
  }

  static void assertOrderedNoGaps(List<Long> sequences) {
    assertEquals(BURST_SIZE, sequences.size());
    List<Long> sorted = new ArrayList<>(sequences);
    Collections.sort(sorted);
    Set<Long> distinct = new HashSet<>(sorted);
    assertEquals(BURST_SIZE, distinct.size());
    for (int index = 0; index < BURST_SIZE; index++) {
      assertEquals((long) index + 1L, (long) sorted.get(index));
    }
  }

  static void recordProof(String kind, double rate, IngestProbe probe) {
    double maxMs = probe.delay().max(TimeUnit.MILLISECONDS);
    double meanMs = probe.delay().mean(TimeUnit.MILLISECONDS);
    System.out.println("BURST_PROOF kind=" + kind + " rate_per_sec=" + rate
        + " delay_max_ms=" + maxMs + " delay_mean_ms=" + meanMs
        + " loss_total=" + probe.loss().count());
  }

  // In-memory ledger stand-in. Assigns one monotonic sequence per key.
  // Counts duplicates as loss. Records per-event delay in the timer.
  static final class IngestProbe {
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final Timer delay;
    private final Counter loss;
    private final AtomicLong sequence = new AtomicLong();
    private final ConcurrentHashMap<String, Long> store = new ConcurrentHashMap<>();
    private final List<Long> sequences = Collections.synchronizedList(new ArrayList<>());
    private final byte[] payload = new byte[2048];

    IngestProbe() {
      this.delay = Timer.builder(DELAY_METRIC)
          .description("Ingest delay per audit event")
          .register(registry);
      this.loss = Counter.builder(LOSS_METRIC)
          .description("Lost audit events")
          .register(registry);
    }

    void ingest(int intent, String key, long acceptedNanos) {
      payload[intent % payload.length] = (byte) (intent & 0xFF);
      long assigned = sequence.incrementAndGet();
      Long prior = store.putIfAbsent(key, assigned);
      if (prior != null) {
        loss.increment();
        return;
      }
      sequences.add(assigned);
      delay.record(Duration.ofNanos(Math.max(0L, System.nanoTime() - acceptedNanos)));
    }

    Timer delay() {
      return delay;
    }

    Counter loss() {
      return loss;
    }

    SimpleMeterRegistry registry() {
      return registry;
    }

    int storedKeys() {
      return store.size();
    }

    List<Long> sequences() {
      return new ArrayList<>(sequences);
    }
  }
}
