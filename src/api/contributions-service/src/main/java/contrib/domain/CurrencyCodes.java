package contrib.domain;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * One canonical currency-code source for every runtime allow-list.
 *
 * <p>The owner decision keeps the persisted vocabulary (NGN, USD, GBP) for
 * stored rows and DB checks, but accepts NGN only for new money movement.
 */
public final class CurrencyCodes {

  /** Declared codes from the persisted currency enum; never shrinks. */
  public static final Set<String> DECLARED = Arrays.stream(Contribution.Currency.values())
      .map(Enum::name)
      .collect(Collectors.toUnmodifiableSet());

  /** Runtime acceptance for new submissions: NGN only. */
  public static final Set<String> ACCEPTED = Set.of(Contribution.Currency.NGN.name());

  private CurrencyCodes() {
  }

  /** Trims and upper-cases with a fixed locale; null for blank input. */
  public static String normalize(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    return raw.trim().toUpperCase(Locale.ROOT);
  }
}
