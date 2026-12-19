package contrib.service;

import contrib.config.CurrencyUnsupportedException;
import contrib.domain.CurrencyCodes;

/** Currency admission shared by virtual-account issuance and its callers. */
final class CurrencyGate {

  private CurrencyGate() {
  }

  /**
   * Returns the canonical code, or rejects before any gateway call or row write.
   *
   * @throws IllegalArgumentException when the code is not a declared currency
   * @throws CurrencyUnsupportedException when the payment rail cannot carry it
   */
  static String require(VirtualAccountService.Gateway gateway, String raw) {
    String code = CurrencyCodes.normalize(raw);
    if (code == null || !CurrencyCodes.DECLARED.contains(code)) {
      throw new IllegalArgumentException("currency is NGN, USD or GBP");
    }
    if (!CurrencyCodes.ACCEPTED.contains(code) || !gateway.supports(code)) {
      throw new CurrencyUnsupportedException(code);
    }
    return code;
  }
}
