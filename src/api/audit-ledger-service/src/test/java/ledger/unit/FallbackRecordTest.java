package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.UUID;
import ledger.domain.FallbackRecord;
import org.junit.jupiter.api.Test;

class FallbackRecordTest {

  private static FallbackRecord record() {
    return new FallbackRecord(
        null,
        "idem-1",
        "{\"kind\":\"tithe\"}",
        7L,
        UUID.fromString("11111111-1111-1111-1111-111111111111"),
        Instant.parse("2026-01-01T00:00:00Z"));
  }

  @Test
  void assignsUuidWhenNull() {
    assertNotNull(record().getBufferId());
  }

  @Test
  void keepsSuppliedUuid() {
    UUID id = UUID.randomUUID();
    FallbackRecord rec =
        new FallbackRecord(id, "idem-2", "{\"kind\":\"tithe\"}", 1L, null, null);
    assertEquals(id, rec.getBufferId());
  }

  @Test
  void startsWithZeroAttemptsAndCanRetry() {
    FallbackRecord rec = record();
    assertEquals(0, rec.getAttemptCount());
    assertFalse(rec.isExhausted());
    assertTrue(rec.canRetry());
  }

  @Test
  void incrementCapsAtMaxAttempts() {
    FallbackRecord rec = record();
    assertTrue(rec.incrementAttempt());
    assertTrue(rec.incrementAttempt());
    assertTrue(rec.incrementAttempt());
    assertEquals(FallbackRecord.MAX_ATTEMPTS, rec.getAttemptCount());
    assertFalse(rec.incrementAttempt());
    assertFalse(rec.incrementAttempt(Instant.now()));
    assertEquals(FallbackRecord.MAX_ATTEMPTS, rec.getAttemptCount());
  }

  @Test
  void exhaustedAndCanRetryTransitions() {
    FallbackRecord rec = record();
    for (int i = 0; i < FallbackRecord.MAX_ATTEMPTS - 1; i++) {
      assertTrue(rec.incrementAttempt());
      assertFalse(rec.isExhausted());
      assertTrue(rec.canRetry());
    }
    assertTrue(rec.incrementAttempt());
    assertTrue(rec.isExhausted());
    assertFalse(rec.canRetry());
  }

  @Test
  void gettersHoldSuppliedValues() {
    UUID correlation = UUID.randomUUID();
    Instant retry = Instant.parse("2026-02-02T00:00:00Z");
    FallbackRecord rec =
        new FallbackRecord(null, "idem-3", "{\"kind\":\"offering\"}", 42L, correlation, retry);
    assertEquals("{\"kind\":\"offering\"}", rec.getLedgerIntent());
    assertEquals(42L, rec.getLedgerIntentSequence());
    assertEquals(correlation, rec.getCorrelationId());
    assertEquals(retry, rec.getNextRetryTime());
    assertEquals("idem-3", rec.getIdempotencyKey());
  }

  @Test
  void incrementWithRetryTimeUpdatesNextRetry() {
    FallbackRecord rec =
        new FallbackRecord(null, "idem-4", "{\"kind\":\"tithe\"}", 3L, null, null);
    Instant next = Instant.parse("2026-03-03T00:00:00Z");
    assertTrue(rec.incrementAttempt(next));
    assertEquals(next, rec.getNextRetryTime());
    assertEquals(1, rec.getAttemptCount());
  }

  @Test
  void prePersistAssignsUuidWhenMissing() throws Exception {
    FallbackRecord rec = record();
    Field bufferId = FallbackRecord.class.getDeclaredField("bufferId");
    bufferId.setAccessible(true);
    bufferId.set(rec, null);
    Method ensureDefaults = FallbackRecord.class.getDeclaredMethod("ensureDefaults");
    ensureDefaults.setAccessible(true);
    ensureDefaults.invoke(rec);
    assertNotNull(rec.getBufferId());
  }
}
