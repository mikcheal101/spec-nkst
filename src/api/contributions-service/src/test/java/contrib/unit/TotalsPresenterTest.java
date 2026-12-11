package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import contrib.domain.Contribution;
import contrib.service.TotalsPresenter;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

// Pure totals checks for FR-014 and SC-005. No Spring, no database.
// Totals sum amountMinor over settled records only, one subtotal per
// currency, with zero conversion between currencies.
class TotalsPresenterTest {

  private final TotalsPresenter presenter = new TotalsPresenter();

  @Test
  void settledSums_groupByCurrency() {
    List<Contribution> gifts = List.of(
        settled(7L, 11L, 21L, 5000L, Contribution.Currency.NGN, "key-001"),
        settled(7L, 11L, 22L, 10000L, Contribution.Currency.NGN, "key-002"),
        settled(7L, 12L, 21L, 200L, Contribution.Currency.USD, "key-003"));

    Map<String, Long> totals = presenter.subtotals(gifts);

    assertEquals(15000L, totals.get("NGN"));
    assertEquals(200L, totals.get("USD"));
    assertEquals(2, totals.size());
  }

  @Test
  void emptySet_returnsZeroSubtotals() {
    assertTrue(presenter.subtotals(List.of()).isEmpty());
  }

  @Test
  void mixedCurrencies_neverConvert() {
    List<Contribution> gifts = List.of(
        settled(7L, 11L, 21L, 5000L, Contribution.Currency.NGN, "key-001"),
        settled(7L, 11L, 21L, 5000L, Contribution.Currency.USD, "key-002"));

    Map<String, Long> totals = presenter.subtotals(gifts);

    assertEquals(5000L, totals.get("NGN"));
    assertEquals(5000L, totals.get("USD"));
    assertEquals(2, totals.size());
  }

  @Test
  void pendingAndFailed_dropOut() {
    Contribution pending = gift(7L, 11L, 21L, 7000L, Contribution.Currency.NGN, "key-001");
    Contribution failed = gift(7L, 11L, 21L, 3000L, Contribution.Currency.NGN, "key-002");
    failed.transitionTo(Contribution.Status.FAILED);
    List<Contribution> gifts = List.of(
        settled(7L, 11L, 21L, 5000L, Contribution.Currency.NGN, "key-003"),
        pending,
        failed);

    Map<String, Long> totals = presenter.subtotals(gifts);

    assertEquals(5000L, totals.get("NGN"));
    assertEquals(1, totals.size());
  }

  @Test
  void reversedAmounts_dropOut() {
    Contribution reversed = settled(7L, 11L, 21L, 9000L,
        Contribution.Currency.NGN, "key-001");
    reversed.transitionTo(Contribution.Status.REVERSED);
    List<Contribution> gifts = List.of(
        settled(7L, 11L, 21L, 5000L, Contribution.Currency.NGN, "key-002"),
        reversed);

    Map<String, Long> totals = presenter.subtotals(gifts);

    assertEquals(5000L, totals.get("NGN"));
    assertEquals(1, totals.size());
  }

  @Test
  void nullList_returnsZeroSubtotals() {
    assertTrue(presenter.subtotals(null).isEmpty());
  }

  @Test
  void nullEntries_areSkipped() {
    List<Contribution> gifts = Arrays.asList(
        settled(7L, 11L, 21L, 5000L, Contribution.Currency.NGN, "key-001"), null);

    Map<String, Long> totals = presenter.subtotals(gifts);

    assertEquals(5000L, totals.get("NGN"));
    assertEquals(1, totals.size());
  }

  @Test
  void nullCurrency_defaultsToNgn() {
    Contribution gift = mock(Contribution.class);
    when(gift.getStatus()).thenReturn(Contribution.Status.SETTLED);
    when(gift.getCurrency()).thenReturn(null);
    when(gift.getAmountMinor()).thenReturn(4000L);

    assertEquals(Map.of("NGN", 4000L), presenter.subtotals(List.of(gift)));
  }

  private static Contribution gift(long churchId, long categoryId, long memberId,
      long amountMinor, Contribution.Currency currency, String key) {
    return new Contribution(churchId, categoryId, memberId, amountMinor,
        currency, key, "ref-" + key);
  }

  private static Contribution settled(long churchId, long categoryId, long memberId,
      long amountMinor, Contribution.Currency currency, String key) {
    Contribution gift = gift(churchId, categoryId, memberId, amountMinor, currency, key);
    gift.transitionTo(Contribution.Status.SETTLED);
    return gift;
  }
}
