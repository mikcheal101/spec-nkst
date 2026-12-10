package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import ledger.config.ErrorHandler;
import ledger.domain.AuditEvent;
import ledger.domain.FallbackRecord;
import ledger.repository.AuditEventRepository;
import ledger.service.IngestRetryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// Branch-gap cover for IngestRetryService: only paths missed by IngestRetryServiceTest.
class IngestRetryServiceBranchesTest {

  static final class FakeEvents implements AuditEventRepository {
    final Set<String> keys = new HashSet<>();

    @Override
    @SuppressWarnings("unchecked")
    public <entityType extends AuditEvent> entityType save(entityType entity) {
      keys.add(entity.getIdempotencyKey());
      return entity;
    }

    @Override
    public Optional<AuditEvent> findById(Long ledgerSequence) {
      return Optional.empty();
    }

    @Override
    public Optional<AuditEvent> findByEventId(UUID eventId) {
      return Optional.empty();
    }

    @Override
    public Optional<AuditEvent> findByIdempotencyKey(String idempotencyKey) {
      return keys.contains(idempotencyKey) ? Optional.of(eventFor(idempotencyKey)) : Optional.empty();
    }

    @Override
    public Optional<AuditEvent> findTopByOrderByLedgerSequenceDesc() {
      return Optional.empty();
    }
  }

  static final class FakeStore implements IngestRetryService.FallbackStore {
    final List<FallbackRecord> ordered = new ArrayList<>();
    boolean failOnSave;
    int lastLimit = -1;
    int deletes;

    @Override
    public FallbackRecord save(FallbackRecord record) {
      if (failOnSave) {
        // Duplicate-key shape: the only save fault buffer() swallows.
        throw new org.springframework.dao.DuplicateKeyException("duplicate key");
      }
      ordered.add(record);
      return record;
    }

    @Override
    public List<FallbackRecord> findOrdered(int limit) {
      lastLimit = limit;
      return ordered.stream().limit(limit).toList();
    }

    @Override
    public void delete(FallbackRecord record) {
      deletes++;
      ordered.remove(record);
    }
  }

  static final class CapturingSleeper implements IngestRetryService.Sleeper {
    final List<Long> seen = new ArrayList<>();

    @Override
    public void sleep(long millis) {
      seen.add(millis);
    }
  }

  static final class InterruptingSleeper implements IngestRetryService.Sleeper {
    @Override
    public void sleep(long millis) throws InterruptedException {
      throw new InterruptedException("boom");
    }
  }

  private FakeEvents events;
  private FakeStore store;
  private IngestRetryService service;

  @BeforeEach
  void setUp() {
    events = new FakeEvents();
    store = new FakeStore();
    service = new IngestRetryService(3, 0, events);
    service.setFallbackStore(store);
    service.setLedgerAppend(record -> {
    });
  }

  @Test
  void bufferSwallowsDuplicateSave() {
    store.failOnSave = true;
    assertNull(service.buffer("dup-key", "{\"op\":\"x\"}", 1L, UUID.randomUUID()));
  }

  @Test
  void bufferRejectsBlankInputs() {
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.buffer(null, "{\"op\":\"x\"}", 1L, UUID.randomUUID()));
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.buffer("   ", "{\"op\":\"x\"}", 1L, UUID.randomUUID()));
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.buffer("key-1", "  ", 1L, UUID.randomUUID()));
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.buffer("key-1", null, 1L, UUID.randomUUID()));
  }

  @Test
  void replaySkipsNullAndBlankRecords() {
    List<String> appended = new ArrayList<>();
    service.setLedgerAppend(record -> appended.add(record.getIdempotencyKey()));
    store.ordered.add(null);
    store.ordered.add(record("   ", 1L));
    store.ordered.add(record("good-key", 2L));
    assertEquals(1, service.replayOrdered(10));
    assertEquals(List.of("good-key"), appended);
  }

  @Test
  void replayClampsNonPositiveLimit() {
    service.setLedgerAppend(record -> {
    });
    store.ordered.add(record("key-1", 1L));
    assertEquals(1, service.replayOrdered(0));
    assertEquals(1, store.lastLimit);
    store.ordered.add(record("key-2", 2L));
    assertEquals(1, service.replayOrdered(-5));
    assertEquals(1, store.lastLimit);
  }

  @Test
  void sleeperInterruptionBecomesRetryableFault() throws Exception {
    withSleeper(service, new InterruptingSleeper());
    try {
      assertThrows(ErrorHandler.RetryableFaultException.class,
          () -> service.executeWithRetry(() -> {
            throw new ErrorHandler.RetryableFaultException();
          }));
      assertTrue(Thread.currentThread().isInterrupted());
    } finally {
      Thread.interrupted();
    }
  }

  @Test
  void maxAttemptsClampToSingleAttempt() throws Exception {
    CapturingSleeper sleeper = new CapturingSleeper();
    IngestRetryService single = new IngestRetryService(0, 0, events);
    withSleeper(single, sleeper);
    AtomicInteger runs = new AtomicInteger();
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> single.executeWithRetry(() -> {
          runs.incrementAndGet();
          throw new ErrorHandler.RetryableFaultException();
        }));
    assertEquals(1, runs.get());
    assertTrue(sleeper.seen.isEmpty());
  }

  @Test
  void maxAttemptsClampToCap() {
    IngestRetryService capped = new IngestRetryService(99, 0, events);
    AtomicInteger runs = new AtomicInteger();
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> capped.executeWithRetry(() -> {
          runs.incrementAndGet();
          throw new ErrorHandler.RetryableFaultException();
        }));
    assertEquals(FallbackRecord.MAX_ATTEMPTS, runs.get());
  }

  @Test
  void negativeBackoffClampedToJitterOnly() throws Exception {
    CapturingSleeper sleeper = new CapturingSleeper();
    IngestRetryService clamped = new IngestRetryService(2, -500, events);
    withSleeper(clamped, sleeper);
    AtomicInteger runs = new AtomicInteger();
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> clamped.executeWithRetry(() -> {
          if (runs.incrementAndGet() == 1) {
            throw new ErrorHandler.RetryableFaultException();
          }
          throw new ErrorHandler.RetryableFaultException();
        }));
    assertEquals(1, sleeper.seen.size());
    assertTrue(sleeper.seen.get(0) >= 0);
  }

  @Test
  void defaultPortsReplayEmptyAndBufferSaves() {
    IngestRetryService defaults = new IngestRetryService(3, 0, events);
    assertEquals(0, defaults.replayOrdered(10));
    assertNotNull(defaults.buffer("fresh-key", "{\"op\":\"x\"}", 4L, UUID.randomUUID()));
  }

  @Test
  void executeRejectsNullOperation() {
    assertThrows(NullPointerException.class, () -> service.executeWithRetry(null));
  }

  private static void withSleeper(IngestRetryService target, IngestRetryService.Sleeper sleeper)
      throws Exception {
    Method setSleeper = IngestRetryService.class
        .getDeclaredMethod("setSleeper", IngestRetryService.Sleeper.class);
    setSleeper.setAccessible(true);
    setSleeper.invoke(target, sleeper);
  }

  private static FallbackRecord record(String key, long sequence) {
    return new FallbackRecord(null, key, "{\"op\":\"x\"}", sequence, UUID.randomUUID(), Instant.now());
  }

  private static AuditEvent eventFor(String key) {
    Instant now = Instant.now();
    return new AuditEvent(UUID.randomUUID(), now, now, 1L, "producer", "type", "actor", null, null,
        AuditEvent.TargetType.CHURCH, null, AuditEvent.Category.AUTH, "action", "svc",
        UUID.randomUUID(), AuditEvent.Outcome.SUCCESS, 1, key, null, null, null, null);
  }
}
