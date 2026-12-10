package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import ledger.config.ErrorHandler;
import ledger.domain.AuditEvent;
import ledger.domain.FallbackRecord;
import ledger.repository.AuditEventRepository;
import ledger.service.IngestRetryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

// Covers bounded retry, fallback buffer, and ordered replay with fake ports.
class IngestRetryServiceTest {

  static final class FakeEvents implements AuditEventRepository {
    private final Map<String, AuditEvent> byKey = new HashMap<>();

    void store(String key) {
      AuditEvent event = eventFor(key);
      byKey.put(key, event);
    }

    @Override
    public <entityType extends AuditEvent> entityType save(entityType entity) {
      byKey.put(entity.getIdempotencyKey(), entity);
      return entity;
    }

    @Override
    public Optional<AuditEvent> findById(Long ledgerSequence) {
      return Optional.empty();
    }

    @Override
    public Optional<AuditEvent> findByEventId(UUID eventId) {
      return byKey.values().stream().filter(e -> eventId.equals(e.getEventId())).findFirst();
    }

    @Override
    public Optional<AuditEvent> findByIdempotencyKey(String idempotencyKey) {
      return Optional.ofNullable(byKey.get(idempotencyKey));
    }

    @Override
    public Optional<AuditEvent> findTopByOrderByLedgerSequenceDesc() {
      return Optional.empty();
    }
  }

  static final class FakeStore implements IngestRetryService.FallbackStore {
    private final Map<String, FallbackRecord> records = new HashMap<>();
    int saves;

    @Override
    public FallbackRecord save(FallbackRecord record) {
      saves++;
      records.put(record.getIdempotencyKey(), record);
      return record;
    }

    @Override
    public List<FallbackRecord> findOrdered(int limit) {
      return records.values().stream()
          .sorted(Comparator.comparingLong(FallbackRecord::getLedgerIntentSequence))
          .limit(limit)
          .toList();
    }

    @Override
    public void delete(FallbackRecord record) {
      records.remove(record.getIdempotencyKey());
    }

    boolean contains(String key) {
      return records.containsKey(key);
    }
  }

  static final class CountingSleeper implements IngestRetryService.Sleeper {
    int sleeps;

    @Override
    public void sleep(long millis) {
      sleeps++;
    }
  }

  static final class FakeAppender implements IngestRetryService.LedgerAppend {
    final List<String> appended = new ArrayList<>();
    final List<String> failKeys = new ArrayList<>();

    @Override
    public void append(FallbackRecord record) {
      if (failKeys.contains(record.getIdempotencyKey())) {
        throw new ErrorHandler.RetryableFaultException();
      }
      appended.add(record.getIdempotencyKey());
    }
  }

  private FakeEvents events;
  private FakeStore store;
  private FakeAppender appender;
  private CountingSleeper sleeper;
  private IngestRetryService service;

  @BeforeEach
  void setUp() throws Exception {
    events = new FakeEvents();
    store = new FakeStore();
    appender = new FakeAppender();
    sleeper = new CountingSleeper();
    service = new IngestRetryService(3, 0, events);
    service.setFallbackStore(store);
    service.setLedgerAppend(appender);
    Method setSleeper = IngestRetryService.class
        .getDeclaredMethod("setSleeper", IngestRetryService.Sleeper.class);
    setSleeper.setAccessible(true);
    setSleeper.invoke(service, sleeper);
  }

  @Test
  void successOnFirstTry() {
    AtomicInteger runs = new AtomicInteger();
    String result = service.executeWithRetry(() -> {
      runs.incrementAndGet();
      return "ok";
    });
    assertEquals("ok", result);
    assertEquals(1, runs.get());
    assertEquals(0, sleeper.sleeps);
  }

  @Test
  void successOnRetry() {
    AtomicInteger runs = new AtomicInteger();
    String result = service.executeWithRetry(() -> {
      if (runs.incrementAndGet() == 1) {
        throw new ErrorHandler.RetryableFaultException();
      }
      return "recovered";
    });
    assertEquals("recovered", result);
    assertEquals(2, runs.get());
    assertEquals(1, sleeper.sleeps);
  }

  @Test
  void exhaustionAfterThreeThrowsRetryable() {
    AtomicInteger runs = new AtomicInteger();
    assertThrows(ErrorHandler.RetryableFaultException.class, () -> service.executeWithRetry(() -> {
      runs.incrementAndGet();
      throw new ErrorHandler.RetryableFaultException();
    }));
    assertEquals(3, runs.get());
    assertEquals(2, sleeper.sleeps);
  }

  @Test
  void nonRetryableErrorsRethrowImmediately() {
    List<Supplier<RuntimeException>> faults = List.of(
        () -> new ErrorHandler.ValidationFailedException("idempotencyKey"),
        ErrorHandler.NoIdentityException::new,
        ErrorHandler.ForbiddenException::new,
        ErrorHandler.ScopeDeniedException::new,
        ErrorHandler.KeyConflictException::new,
        ErrorHandler.EventIdConflictException::new,
        ErrorHandler.RateExceededException::new,
        () -> new DataIntegrityViolationException("uk_fallback_idempotency"));
    assertEquals(8, faults.size());
    for (Supplier<RuntimeException> fault : faults) {
      AtomicInteger runs = new AtomicInteger();
      RuntimeException failure = fault.get();
      RuntimeException thrown = assertThrows(failure.getClass(), () -> service.executeWithRetry(() -> {
        runs.incrementAndGet();
        throw failure;
      }));
      assertSame(failure, thrown);
      assertEquals(1, runs.get(), "must not retry " + failure.getClass().getSimpleName());
    }
    assertEquals(0, sleeper.sleeps);
  }

  @Test
  void bufferSkipsAlreadyStoredKey() {
    events.store("key-1");
    FallbackRecord saved = service.buffer("key-1", "{\"op\":\"x\"}", 1L, UUID.randomUUID());
    assertNull(saved);
    assertEquals(0, store.saves);
  }

  @Test
  void bufferStartsRetryableWithBackoffDueTime() {
    UUID correlation = UUID.randomUUID();
    Instant before = Instant.now();
    FallbackRecord saved = service.buffer("key-9", "{\"op\":\"x\"}", 7L, correlation);
    assertNotNull(saved);
    assertEquals(0, saved.getAttemptCount());
    assertTrue(saved.canRetry());
    assertFalse(saved.isExhausted());
    assertNotNull(saved.getNextRetryTime());
    assertFalse(saved.getNextRetryTime().isBefore(before));
    assertEquals("key-9", saved.getIdempotencyKey());
    assertEquals(7L, saved.getLedgerIntentSequence());
    assertEquals(correlation, saved.getCorrelationId());
    assertTrue(store.contains("key-9"));
  }

  @Test
  void bufferSkipsDuplicateKeyViolation() {
    service.setFallbackStore(failingStore(new DataIntegrityViolationException("duplicate")));
    assertNull(service.buffer("dup-key", "{\"op\":\"x\"}", 1L, UUID.randomUUID()));
  }

  @Test
  void bufferPropagatesNonDuplicateFailures() {
    service.setFallbackStore(failingStore(new IllegalStateException("outage")));
    assertThrows(IllegalStateException.class,
        () -> service.buffer("key-x", "{\"op\":\"x\"}", 1L, UUID.randomUUID()));
    assertFalse(store.contains("key-x"));
  }

  @Test
  void replayOrderedDeliversInOrderAndStopsAtFirstFailure() {
    store.save(record("key-1", 1L));
    store.save(record("key-2", 2L));
    store.save(record("key-3", 3L));
    appender.failKeys.add("key-2");
    int replayed = service.replayOrdered(10);
    assertEquals(1, replayed);
    assertEquals(List.of("key-1"), appender.appended);
    assertTrue(store.contains("key-2"));
    assertTrue(store.contains("key-3"));
    appender.failKeys.clear();
    int resumed = service.replayOrdered(10);
    assertEquals(2, resumed);
    assertEquals(List.of("key-1", "key-2", "key-3"), appender.appended);
  }

  @Test
  void replaySkipsAlreadyStored() {
    events.store("key-1");
    store.save(record("key-1", 1L));
    store.save(record("key-2", 2L));
    int replayed = service.replayOrdered(10);
    assertEquals(1, replayed);
    assertEquals(List.of("key-2"), appender.appended);
  }

  private static FallbackRecord record(String key, long sequence) {
    return new FallbackRecord(null, key, "{\"op\":\"x\"}", sequence, UUID.randomUUID(), Instant.now());
  }

  private static IngestRetryService.FallbackStore failingStore(RuntimeException failure) {
    return new IngestRetryService.FallbackStore() {
      @Override
      public FallbackRecord save(FallbackRecord record) {
        throw failure;
      }

      @Override
      public List<FallbackRecord> findOrdered(int limit) {
        return List.of();
      }

      @Override
      public void delete(FallbackRecord record) {
      }
    };
  }

  private static AuditEvent eventFor(String key) {
    Instant now = Instant.now();
    return new AuditEvent(UUID.randomUUID(), now, now, 1L, "producer", "type", "actor", null, null,
        AuditEvent.TargetType.CHURCH, null, AuditEvent.Category.AUTH, "action", "svc",
        UUID.randomUUID(), AuditEvent.Outcome.SUCCESS, 1, key, null, null, null, null);
  }
}
