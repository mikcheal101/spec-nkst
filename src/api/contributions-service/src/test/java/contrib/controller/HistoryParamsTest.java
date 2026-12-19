package contrib.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import contrib.config.ErrorHandler;
import contrib.domain.Contribution;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** T057 query-parameter parsing: blanks unbounded, known values parsed, bad values 400. */
class HistoryParamsTest {

  @Test
  void blanksMeanUnbounded() {
    assertNull(HistoryParams.status(" "));
    assertNull(HistoryParams.status(null));
    assertNull(HistoryParams.currency(""));
    assertNull(HistoryParams.from(null));
    assertNull(HistoryParams.to(" "));
  }

  @Test
  void knownValuesParseCaseInsensitively() {
    assertEquals(Contribution.Status.SETTLED, HistoryParams.status(" settled "));
    assertEquals(Contribution.Currency.GBP, HistoryParams.currency("gbp"));
  }

  @Test
  void datesAreUtcCalendarDays() {
    assertEquals(Instant.parse("2026-12-01T00:00:00Z"), HistoryParams.from("2026-12-01"));
    assertEquals(Instant.parse("2026-12-02T00:00:00Z"), HistoryParams.to("2026-12-01"));
  }

  @Test
  void unknownValuesFailWithTheField() {
    assertEquals("status", assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> HistoryParams.status("unknown")).fieldName());
    assertEquals("currency", assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> HistoryParams.currency("BTC")).fieldName());
    assertEquals("from", assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> HistoryParams.from("12-01-2026")).fieldName());
    assertEquals("to", assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> HistoryParams.to("nope")).fieldName());
  }
}
