package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.service.TotalsPresenter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * T046 [US2] currency-separated totals (FR-026, SC-006).
 *
 * <p>Each currency keeps its own subtotal. NGN, USD, and GBP are never added
 * together and no combined key exists. Only settled records count.
 *
 * <p>Red-first note: the GBP case fails until {@code Contribution.Currency}
 * and {@code ContributionCategory.Currency} carry GBP. FR-021 and the
 * OpenAPI enum list GBP, while both enums currently stop at NGN and USD.
 * A GBP contribution cannot be constructed before the enum changes, so
 * the separation rule itself is proven with NGN and USD.
 */
class CurrencyTotalsTest {

  private final TotalsPresenter presenter = new TotalsPresenter();

  private static Contribution gift(long amountMinor, Contribution.Currency currency,
      String key) {
    return new Contribution(7L, 11L, 21L, amountMinor, currency, key, "ref-" + key);
  }

  private static Contribution settled(long amountMinor, Contribution.Currency currency,
      String key) {
    Contribution gift = gift(amountMinor, currency, key);
    gift.transitionTo(Contribution.Status.SETTLED);
    return gift;
  }

  @Test
  void mixedCurrencies_produceOneSubtotalPerCurrency() {
    Map<String, Long> totals = presenter.subtotals(List.of(
        settled(5_000L, Contribution.Currency.NGN, "k1"),
        settled(10_000L, Contribution.Currency.NGN, "k2"),
        settled(200L, Contribution.Currency.USD, "k3")));

    assertEquals(15_000L, totals.get("NGN"));
    assertEquals(200L, totals.get("USD"));
    assertEquals(Set.of("NGN", "USD"), totals.keySet());
    assertFalse(totals.containsKey("TOTAL"), "a combined total key must never exist");
  }

  @Test
  void equalMinorAmounts_inDifferentCurrencies_stayDistinct() {
    Map<String, Long> totals = presenter.subtotals(List.of(
        settled(5_000L, Contribution.Currency.NGN, "k1"),
        settled(5_000L, Contribution.Currency.USD, "k2")));

    assertEquals(5_000L, totals.get("NGN"));
    assertEquals(5_000L, totals.get("USD"));
    assertEquals(2, totals.size());
    assertFalse(totals.containsValue(10_000L), "currencies were added together");
  }

  @Test
  void pendingFailedAndReversed_neverEnterTotals() {
    Contribution pending = gift(7_000L, Contribution.Currency.NGN, "k1");
    Contribution failed = gift(3_000L, Contribution.Currency.NGN, "k2");
    failed.transitionTo(Contribution.Status.FAILED);
    Contribution reversed = settled(9_000L, Contribution.Currency.NGN, "k3");
    reversed.transitionTo(Contribution.Status.REVERSED);
    Contribution kept = settled(5_000L, Contribution.Currency.NGN, "k4");

    Map<String, Long> totals = presenter.subtotals(List.of(pending, failed, reversed, kept));

    assertEquals(Map.of("NGN", 5_000L), totals);
  }

  @Test
  void emptyAndNull_yieldNoTotals() {
    assertTrue(presenter.subtotals(List.of()).isEmpty());
    assertTrue(presenter.subtotals(null).isEmpty());
  }

  @Test
  void gbp_isASupportedCurrency() {
    Set<String> contributionCurrencies = Stream.of(Contribution.Currency.values())
        .map(Enum::name).collect(Collectors.toSet());
    Set<String> categoryCurrencies = Stream.of(ContributionCategory.Currency.values())
        .map(Enum::name).collect(Collectors.toSet());

    assertTrue(contributionCurrencies.contains("GBP"),
        "FR-021 allows GBP but Contribution.Currency lacks it");
    assertTrue(categoryCurrencies.contains("GBP"),
        "FR-021 allows GBP but ContributionCategory.Currency lacks it");
  }
}
