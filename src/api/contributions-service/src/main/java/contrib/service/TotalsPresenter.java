package contrib.service;

import contrib.domain.Contribution;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

// Groups settled gifts into per-currency subtotals.
@Component
public class TotalsPresenter {

  // Sums amountMinor over settled records only, keyed by currency.
  public Map<String, Long> subtotals(List<Contribution> gifts) {
    if (gifts == null || gifts.isEmpty()) {
      return Map.of();
    }
    Map<String, Long> totals = new LinkedHashMap<>();
    for (Contribution gift : gifts) {
      if (gift == null || gift.getStatus() != Contribution.Status.SETTLED) {
        continue;
      }
      String key = currencyKey(gift);
      totals.merge(key, gift.getAmountMinor(), Long::sum);
    }
    return Collections.unmodifiableMap(totals);
  }

  // Currency key for one gift, defaulting to NGN when unset.
  private String currencyKey(Contribution gift) {
    Contribution.Currency currency = gift.getCurrency();
    return Objects.toString(currency == null ? null : currency.name(), "NGN");
  }
}
