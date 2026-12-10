package ledger.domain;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Objects;
import org.springframework.stereotype.Component;

// Monotonic guard for server timestamps. It never moves backward.
// It holds the last issued instant. Each step returns a value
// that is never earlier than the last issued value.
@Component
public final class LedgerClock {

  private final Clock clock;
  private Instant last;

  // Build with the system UTC clock. Last starts at epoch.
  public LedgerClock() {
    this(Clock.systemUTC());
  }

  // Build with a fixed clock. Tests use this path.
  public LedgerClock(Clock clock) {
    this.clock = Objects.requireNonNull(clock, "clock");
    this.last = Instant.EPOCH;
  }

  // Build with a fixed clock and a known last value.
  // The service uses this path after restart with the stored maximum.
  public LedgerClock(Clock clock, Instant last) {
    this.clock = Objects.requireNonNull(clock, "clock");
    this.last = last == null ? Instant.EPOCH : last;
  }

  // Read the next server timestamp. It never steps backward.
  // When the wall clock steps back, it repeats the last value.
  public synchronized Instant now() {
    return tick(clock.instant());
  }

  // Apply the never-earlier-than-last rule to one observed value.
  // Returns the last value when the observed value steps backward.
  public synchronized Instant tick(Instant observed) {
    Instant seen = observed == null ? last : observed;
    if (seen.isAfter(last)) {
      last = seen;
    }
    return last;
  }

  // Adopt a stored maximum after restart. It never steps backward.
  public synchronized void restore(Instant stored) {
    if (stored != null && stored.isAfter(last)) {
      last = stored;
    }
  }

  // Read the last issued value without stepping the clock.
  public synchronized Instant last() {
    return last;
  }

  // Read the zone of the backing clock. UTC is required.
  public synchronized ZoneOffset zone() {
    return ZoneOffset.UTC;
  }
}
