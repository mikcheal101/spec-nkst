package contrib.gateway;

import contrib.config.ErrorHandler;
import contrib.domain.CurrencyCodes;
import contrib.service.PaystackClient;
import contrib.service.VirtualAccountService;
import java.util.stream.Stream;

/**
 * Paystack dedicated virtual-account adapter (T060).
 *
 * <p>Bridges the {@link VirtualAccountService.Gateway} port to
 * {@link PaystackClient}. Customer identity and preferred bank arrive from
 * deployment configuration; a missing value fails closed before any gateway
 * call. The secret key stays inside PaystackClient on the server, so this
 * adapter never sees or returns credentials.
 */
public final class PaystackVirtualAccountAdapter {

  // Paystack issues dedicated accounts in the merchant's settlement currency.
  // This deployment settles in NGN, so no other currency can ride this rail.
  private static final String RAIL_CURRENCY = "NGN";

  private PaystackVirtualAccountAdapter() {
  }

  /**
   * Builds the virtual-account port for one configured customer.
   *
   * @param paystack the server-side gateway client, never null
   * @param preferredBank the configured bank, blank fails closed
   * @param customer the configured account holder, blank fields fail closed
   * @return the gateway port backed by Paystack
   */
  public static VirtualAccountService.Gateway forCustomer(PaystackClient paystack,
      String preferredBank, PaystackClient.DedicatedCustomer customer) {
    return new VirtualAccountService.Gateway() {
      @Override
      public VirtualAccountService.VirtualAccount request(Long churchId, Long contributionId,
          long amountMinor, String currency, String reference) {
        requireConfigured(customer, preferredBank);
        PaystackClient.DedicatedAccount assigned =
            paystack.assignDedicatedAccount(customer, preferredBank, reference);
        return new VirtualAccountService.VirtualAccount(assigned.accountNumber(),
            assigned.bankName(), accountName(customer, assigned), amountMinor, currency,
            reference, contributionId);
      }

      @Override
      public boolean supports(String currency) {
        return RAIL_CURRENCY.equals(CurrencyCodes.normalize(currency));
      }
    };
  }

  // Fails closed when deployment configuration is incomplete.
  private static void requireConfigured(PaystackClient.DedicatedCustomer customer,
      String preferredBank) {
    boolean missing = Stream.of(customer.email(), customer.firstName(), customer.lastName(),
        customer.phone(), customer.country(), preferredBank)
        .anyMatch(value -> value == null || value.isBlank());
    if (missing) {
      throw new ErrorHandler.RetryableFaultException();
    }
  }

  // Uses the gateway name when present, else the configured customer name.
  private static String accountName(PaystackClient.DedicatedCustomer customer,
      PaystackClient.DedicatedAccount assigned) {
    if (assigned.accountName() != null && !assigned.accountName().isBlank()) {
      return assigned.accountName().trim();
    }
    return (customer.firstName() + " " + customer.lastName()).trim();
  }
}
