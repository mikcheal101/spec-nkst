package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import ledger.domain.LedgerClock;
import org.junit.jupiter.api.Test;

// Monotonic guard for server timestamps. Never moves backward.
class LedgerClockTest {

  private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
  private static final Instant T1 = T0.plusSeconds(10);
  private static final Instant T2 = T0.plusSeconds(20);

  private static LedgerClock fixedAt(Instant instant) {
    return new LedgerClock(Clock.fixed(instant, ZoneOffset.UTC));
  }

  // Mutable wall clock so now() can observe backward steps.
  private static final class StepClock extends Clock {
    private final AtomicReference<Instant> current;

    StepClock(Instant start) {
      this.current = new AtomicReference<>(start);
    }

    void moveTo(Instant next) {
      current.set(next);
    }

    @Override
    public Instant instant() {
      return current.get();
    }

    @Override
    public java.time.ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(java.time.ZoneId zone) {
      return this;
    }
  }

  @Test
  void nowAdvancesWithWallClock() {
    StepClock wall = new StepClock(T0);
    LedgerClock clock = new LedgerClock(wall);
    assertEquals(T0, clock.now());
    wall.moveTo(T1);
    assertEquals(T1, clock.now());
  }

  @Test
  void nowRepeatsLastWhenWallStepsBackward() {
    StepClock wall = new StepClock(T2);
    LedgerClock clock = new LedgerClock(wall);
    assertEquals(T2, clock.now());
    wall.moveTo(T0);
    assertEquals(T2, clock.now());
    assertEquals(T2, clock.now());
  }

  @Test
  void nowRepeatsLastOnEqualInstant() {
    LedgerClock clock = fixedAt(T1);
    assertEquals(T1, clock.now());
    assertEquals(T1, clock.now());
  }

  @Test
  void tickAdoptsLaterInstant() {
    LedgerClock clock = fixedAt(T0);
    assertEquals(T0, clock.now());
    assertEquals(T1, clock.tick(T1));
    assertEquals(T1, clock.last());
  }

  @Test
  void tickIgnoresEarlierInstant() {
    LedgerClock clock = fixedAt(T0);
    assertEquals(T1, clock.tick(T1));
    assertEquals(T1, clock.tick(T0));
    assertEquals(T1, clock.last());
  }

  @Test
  void tickIgnoresEqualInstant() {
    LedgerClock clock = fixedAt(T1);
    assertEquals(T1, clock.tick(T1));
    assertEquals(T1, clock.tick(T1));
  }

  @Test
  void tickNullKeepsLast() {
    LedgerClock clock = fixedAt(T1);
    clock.tick(T1);
    assertEquals(T1, clock.tick(null));
    assertEquals(T1, clock.last());
  }

  @Test
  void tickNullOnFreshClockStaysAtEpoch() {
    LedgerClock clock = new LedgerClock(Clock.fixed(T0, ZoneOffset.UTC), null);
    assertEquals(Instant.EPOCH, clock.tick(null));
  }

  @Test
  void restoreEarlierNeverStepsBack() {
    LedgerClock clock = fixedAt(T0);
    clock.restore(T2);
    clock.restore(T1);
    assertEquals(T2, clock.last());
  }

  @Test
  void restoreLaterAdoptsStoredMaximum() {
    LedgerClock clock = fixedAt(T0);
    clock.restore(T2);
    assertEquals(T2, clock.last());
    assertEquals(T2, clock.now());
  }

  @Test
  void restoreNullIsIgnored() {
    LedgerClock clock = fixedAt(T0);
    clock.restore(T1);
    clock.restore(null);
    assertEquals(T1, clock.last());
  }

  @Test
  void restoreEqualIsIgnored() {
    LedgerClock clock = fixedAt(T0);
    clock.restore(T1);
    clock.restore(T1);
    assertEquals(T1, clock.last());
  }

  @Test
  void lastPeeksWithoutStepping() {
    StepClock wall = new StepClock(T1);
    LedgerClock clock = new LedgerClock(wall);
    assertEquals(Instant.EPOCH, clock.last());
    wall.moveTo(T2);
    assertEquals(Instant.EPOCH, clock.last());
    assertEquals(T2, clock.now());
    assertEquals(T2, clock.last());
  }

  @Test
  void zoneIsUtc() {
    assertEquals(ZoneOffset.UTC, fixedAt(T0).zone());
  }

  @Test
  void sameInstantInstanceIsReturned() {
    LedgerClock clock = fixedAt(T1);
    Instant first = clock.tick(T1);
    assertSame(first, clock.tick(T0));
    assertSame(first, clock.last());
  }

  @Test
  void fixedClockIsDeterministic() {
    LedgerClock first = fixedAt(T1);
    LedgerClock second = fixedAt(T1);
    assertEquals(first.now(), second.now());
    // Wall clock behind last still yields last, so skew never leaks out.
    first.tick(T2);
    assertEquals(T2, first.now());
    assertEquals(T1, second.now());
    assertTrue(first.now().compareTo(second.now()) > 0);
  }

  @Test
  void restartFromStoredMaximumStaysMonotonic() {
    LedgerClock restarted = new LedgerClock(Clock.fixed(T0, ZoneOffset.UTC), T2);
    assertEquals(T2, restarted.last());
    assertEquals(T2, restarted.now());
    restarted.restore(T1);
    assertEquals(T2, restarted.last());
  }
}
