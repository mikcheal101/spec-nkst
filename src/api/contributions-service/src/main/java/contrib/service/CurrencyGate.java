package contrib.service;

import contrib.config.CurrencyUnsupportedException;
import contrib.config.ErrorHandler;
import contrib.domain.Contribution;
import contrib.domain.CurrencyCodes;

/** Currency admission shared by virtual-account issuance and its callers. */
final class CurrencyGate {

  private CurrencyGate() {
  }

  /**
   * Parses one persisted code, mapping unknown input to the coded validation failure.
   *
   * @throws ErrorHandler.ValidationFailedException when the code is blank or undeclared
   */
  static Contribution.Currency parse(String raw) {
    try {
      return CurrencyCodes.parse(raw);
    } catch (IllegalArgumentException ex) {
      throw new ErrorHandler.ValidationFailedException("currency");
    }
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
    if (!CurrencyCodes.isAccepted(code) || !gateway.supports(code)) {
      throw new CurrencyUnsupportedException(code);
    }
    return code;
  }
}
