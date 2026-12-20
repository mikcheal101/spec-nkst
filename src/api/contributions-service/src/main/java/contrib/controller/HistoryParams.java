package contrib.controller;

import contrib.config.ErrorHandler;
import contrib.domain.Contribution;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/**
 * Query-parameter parsing for member contribution history (FR-027).
 *
 * <p>A blank value means unbounded. An unknown status or currency and a
 * malformed date fail with the coded 400 before any query runs. Dates are
 * UTC calendar days: {@code from} is inclusive at day start and {@code to}
 * is inclusive through its whole day.
 */
final class HistoryParams {

  private static final long ONE_DAY_SECONDS = 86_400L;

  private HistoryParams() {
  }

  static Contribution.Status status(String raw) {
    if (blank(raw)) {
      return null;
    }
    try {
      return Contribution.Status.valueOf(raw.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new ErrorHandler.ValidationFailedException("status");
    }
  }

  static Contribution.Currency currency(String raw) {
    if (blank(raw)) {
      return null;
    }
    try {
      return Contribution.Currency.valueOf(raw.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new ErrorHandler.ValidationFailedException("currency");
    }
  }

  static Instant from(String raw) {
    return dayStart(raw, "from");
  }

  static Instant to(String raw) {
    Instant start = dayStart(raw, "to");
    return start == null ? null : start.plusSeconds(ONE_DAY_SECONDS);
  }

  private static Instant dayStart(String raw, String field) {
    if (blank(raw)) {
      return null;
    }
    try {
      return LocalDate.parse(raw.trim()).atStartOfDay(ZoneOffset.UTC).toInstant();
    } catch (DateTimeParseException ex) {
      throw new ErrorHandler.ValidationFailedException(field);
    }
  }

  private static boolean blank(String raw) {
    return raw == null || raw.isBlank();
  }
}
