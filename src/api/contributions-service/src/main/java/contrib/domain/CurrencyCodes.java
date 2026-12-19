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

  /** Reports true only when the normalized code is accepted for new money movement. */
  public static boolean isAccepted(String raw) {
    String code = normalize(raw);
    return code != null && ACCEPTED.contains(code);
  }

  /**
   * Parses one declared currency code case-insensitively.
   *
   * @throws IllegalArgumentException when the code is blank or not declared
   */
  public static Contribution.Currency parse(String raw) {
    String code = normalize(raw);
    if (code == null) {
      throw new IllegalArgumentException("currency is required");
    }
    try {
      return Contribution.Currency.valueOf(code);
    } catch (IllegalArgumentException ex) {
      throw new IllegalArgumentException("currency is not declared");
    }
  }

  /** Trims and upper-cases with a fixed locale; null for blank input. */
  public static String normalize(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    return raw.trim().toUpperCase(Locale.ROOT);
  }
}
