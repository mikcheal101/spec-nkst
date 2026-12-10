package ledger.service;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import ledger.config.ErrorHandler;
import ledger.domain.FallbackRecord;
import ledger.repository.AuditEventRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Bounded retry with fallback buffer per FR-021 and FR-022.
// Retries 3 attempts with backoff plus jitter, then buffers
// to MySQL fallback_buffer. Replay runs in ledger-intent order
// with an idempotency check so stored events never duplicate.
@Service
public class IngestRetryService {

  // One retryable unit of ingest work.
  public interface RetryOperation<T> {
    T run();
  }

  // Persistence port for the fallback_buffer table.
  public interface FallbackStore {
    FallbackRecord save(FallbackRecord record);

    List<FallbackRecord> findOrdered(int limit);

    void delete(FallbackRecord record);
  }

  // Append port used during ordered replay.
  public interface LedgerAppend {
    void append(FallbackRecord record);
  }

  // Sleep port. Tests replace it to skip real waiting.
  public interface Sleeper {
    void sleep(long millis) throws InterruptedException;
  }

  private static final Logger LOG = LoggerFactory.getLogger(IngestRetryService.class);
  static final long JITTER_BOUND_MS = 50L;

  private final int maxAttempts;
  private final long backoffMs;
  private final AuditEventRepository events;
  private volatile FallbackStore store = new NoStore();
  private volatile LedgerAppend appender = (record) -> {
    throw new ErrorHandler.RetryableFaultException();
  };
  private volatile Sleeper sleeper = Thread::sleep;

  public IngestRetryService(
      @Value("${ledger.ingest.max-attempts:3}") int maxAttempts,
      @Value("${ledger.ingest.backoff-ms:200}") long backoffMs,
      AuditEventRepository events) {
    this.maxAttempts = Math.min(Math.max(maxAttempts, 1), FallbackRecord.MAX_ATTEMPTS);
    this.backoffMs = Math.max(backoffMs, 0L);
    this.events = Objects.requireNonNull(events, "events");
  }

  // Optional wiring keeps this bean valid before adapters land.
  @Autowired(required = false)
  public void setFallbackStore(FallbackStore store) {
    this.store = Objects.requireNonNull(store, "store");
  }

  // Optional wiring keeps this bean valid before adapters land.
  @Autowired(required = false)
  public void setLedgerAppend(LedgerAppend appender) {
    this.appender = Objects.requireNonNull(appender, "appender");
  }

  void setSleeper(Sleeper sleeper) {
    this.sleeper = Objects.requireNonNull(sleeper, "sleeper");
  }

  // Runs one operation with bounded retry. Throws RetryableFault on exhaustion.
  public <T> T executeWithRetry(RetryOperation<T> operation) {
    Objects.requireNonNull(operation, "operation");
    int attempts = Math.max(maxAttempts, 1);
    for (int attempt = 1; attempt <= attempts; attempt++) {
      try {
        return operation.run();
      } catch (RuntimeException failure) {
        if (!isRetryable(failure) || attempt >= attempts) {
          throw failure;
        }
        backoff(attempt);
      }
    }
    throw new ErrorHandler.RetryableFaultException();
  }

  // Buffers one redacted ledger intent after the third failure.
  // Skips the buffer when the key already reached the ledger.
  @Transactional
  public FallbackRecord buffer(String key, String intent, long sequence, UUID correlation) {
    if (blank(key) || blank(intent)) {
      throw new ErrorHandler.ValidationFailedException("idempotencyKey");
    }
    if (events.findByIdempotencyKey(key.trim()).isPresent()) {
      return null;
    }
    // Fresh rows start retryable at attempt 0 with a backoff due time.
    Instant due = Instant.now().plusMillis(computeDelayMs(1));
    FallbackRecord record = new FallbackRecord(null, key.trim(), intent,
        sequence, correlation, due);
    try {
      return store.save(record);
    } catch (DataIntegrityViolationException duplicate) {
      LOG.warn("INGEST_BUFFER_DUPLICATE keyHash={}", key.trim().hashCode());
      return null;
    }
  }

  // Replays buffered intents in ledger-intent order. Skips stored keys.
  // Stops at the first failure to keep order. Returns replayed count.
  @Transactional
  public int replayOrdered(int limit) {
    int count = 0;
    List<FallbackRecord> due = store.findOrdered(Math.max(limit, 1));
    for (FallbackRecord record : due) {
      if (record == null || blank(record.getIdempotencyKey())) {
        continue;
      }
      if (events.findByIdempotencyKey(record.getIdempotencyKey()).isPresent()) {
        store.delete(record);
        continue;
      }
      try {
        appender.append(record);
      } catch (RuntimeException failure) {
        LOG.warn("INGEST_REPLAY_RETRY keyHash={}", record.getIdempotencyKey().hashCode());
        break;
      }
      store.delete(record);
      count++;
    }
    return count;
  }

  // Exponential backoff plus jitter between attempts.
  long computeDelayMs(int attempt) {
    long grown = backoffMs * (1L << Math.max(attempt - 1, 0));
    long jitter = ThreadLocalRandom.current().nextLong(JITTER_BOUND_MS + 1);
    return grown + jitter;
  }

  private void backoff(int attempt) {
    try {
      sleeper.sleep(computeDelayMs(attempt));
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new ErrorHandler.RetryableFaultException();
    }
  }

  // Integrity violations must not retry: the row already exists, so callers
  // buffer directly instead of burning attempts on a poison intent.
  private static boolean isRetryable(RuntimeException failure) {
    return !(failure instanceof ErrorHandler.ValidationFailedException
        || failure instanceof ErrorHandler.NoIdentityException
        || failure instanceof ErrorHandler.ForbiddenException
        || failure instanceof ErrorHandler.ScopeDeniedException
        || failure instanceof ErrorHandler.KeyConflictException
        || failure instanceof ErrorHandler.EventIdConflictException
        || failure instanceof ErrorHandler.RateExceededException
        || failure instanceof DataIntegrityViolationException);
  }

  private static boolean blank(String value) {
    return value == null || value.trim().isEmpty();
  }

  private static final class NoStore implements FallbackStore {
    @Override
    public FallbackRecord save(FallbackRecord record) {
      return record;
    }

    @Override
    public List<FallbackRecord> findOrdered(int limit) {
      return List.of();
    }

    @Override
    public void delete(FallbackRecord record) {
    }
  }
}
