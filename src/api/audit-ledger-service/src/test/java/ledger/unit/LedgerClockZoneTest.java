package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import ledger.domain.LedgerClock;
import org.junit.jupiter.api.Test;

// Clock zone tests for 021-audit-log-ledger. No Spring, no Docker.
// UTC is a construction invariant, so zone() truthfully reports UTC.
class LedgerClockZoneTest {

  private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");

  @Test
  void zoneReportsUtcForUtcClock() {
    assertEquals(ZoneOffset.UTC, new LedgerClock(Clock.systemUTC()).zone());
  }

  @Test
  void zoneReportsUtcForFixedUtcClock() {
    LedgerClock clock = new LedgerClock(Clock.fixed(T0, ZoneOffset.UTC));

    assertEquals(ZoneOffset.UTC, clock.zone());
  }

  @Test
  void nonUtcClockRejectedAtConstruction() {
    Clock shifted = Clock.fixed(T0, ZoneOffset.ofHours(2));

    assertThrows(IllegalArgumentException.class, () -> new LedgerClock(shifted));
    assertThrows(IllegalArgumentException.class,
        () -> new LedgerClock(shifted, T0));
  }
}
