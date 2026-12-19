package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import contrib.config.CurrencyUnsupportedException;
import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.domain.ContributionValidator;
import contrib.domain.ContributionValidator.SubmitRequest;
import contrib.domain.ContributionValidator.Violation;
import contrib.domain.CurrencyCodes;
import contrib.gateway.PaystackVirtualAccountAdapter;
import contrib.service.PaystackClient;
import contrib.service.VirtualAccountService;
import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

// Currency policy across layers: the persisted vocabulary stays complete while
// every runtime rail accepts NGN only (owner decision, stored rows unaffected).
class CurrencyLayersTest {

  private static SubmitRequest request(String currency) {
    return new SubmitRequest(currency, 5_000L, currency, 100L, 100_000L, "key-1", "ref-1");
  }

  private static Set<String> codes(String currency) {
    return ContributionValidator.validateSubmit(request(currency)).stream()
        .map(Violation::code)
        .collect(Collectors.toSet());
  }

  @ParameterizedTest
  @EnumSource(Contribution.Currency.class)
  void persistedVocabularyStaysComplete(Contribution.Currency currency) {
    assertEquals(currency.name(), Contribution.Currency.valueOf(currency.name()).name());
    assertEquals(currency.name(), ContributionCategory.Currency.valueOf(currency.name()).name());
  }

  @ParameterizedTest
  @EnumSource(Contribution.Currency.class)
  void validatorAcceptsOnlyNgnInAnyCase(Contribution.Currency currency) {
    Set<String> canonical = codes(currency.name());
    if (currency == Contribution.Currency.NGN) {
      assertTrue(canonical.isEmpty());
    } else {
      assertTrue(canonical.contains("CURRENCY_UNSUPPORTED"));
    }
    assertEquals(canonical, codes(currency.name().toLowerCase(Locale.ROOT)));
  }

  @ParameterizedTest
  @EnumSource(Contribution.Currency.class)
  void virtualAccountsAcceptOnlyNgnEvenWhenRailIsPermissive(
      Contribution.Currency currency) {
    VirtualAccountService.Gateway permissive = new VirtualAccountService.Gateway() {
      @Override
      public VirtualAccountService.VirtualAccount request(Long churchId, Long contributionId,
          long amountMinor, String currencyCode, String reference) {
        return new VirtualAccountService.VirtualAccount("0123456789", "Example Bank",
            amountMinor, currencyCode, reference, contributionId);
      }
    };
    VirtualAccountService accounts = new VirtualAccountService(permissive);
    if (currency == Contribution.Currency.NGN) {
      assertEquals("NGN", accounts.issue(7L, 11L, 5000L, currency.name(), "ref-1").currency());
    } else {
      assertThrows(CurrencyUnsupportedException.class,
          () -> accounts.issue(7L, 11L, 5000L, currency.name(), "ref-1"));
    }
  }

  @ParameterizedTest
  @EnumSource(Contribution.Currency.class)
  void paystackRailReportsOnlyNgn(Contribution.Currency currency) {
    PaystackClient paystack = mock(PaystackClient.class);
    VirtualAccountService.Gateway rail = PaystackVirtualAccountAdapter.forCustomer(
        paystack, "test-bank",
        new PaystackClient.DedicatedCustomer("e@x.test", "A", "B", "+234", "NG"));

    boolean ngn = currency == Contribution.Currency.NGN;
    assertEquals(ngn, rail.supports(currency.name()));
    assertEquals(ngn, rail.supports(currency.name().toLowerCase(Locale.ROOT)));
  }

  @Test
  void gbpCategoryStaysStoredWhileGbpSubmitIsRejected() {
    ContributionCategory gbp = new ContributionCategory(1L, "Mission",
        ContributionCategory.CategoryType.OFFERING, ContributionCategory.Currency.GBP,
        true, 100L, 100_000L);

    assertEquals(ContributionCategory.Currency.GBP, gbp.getCurrency());
    assertFalse(gbp.isSubmittable(), "a stored GBP row is never advertised as submittable");
    SubmitRequest request = new SubmitRequest("GBP", 5_000L, gbp.getCurrency().name(),
        gbp.getMinAmountMinor(), gbp.getMaxAmountMinor(), "key-gbp", "ref-gbp");
    assertTrue(ContributionValidator.validateSubmit(request).stream()
        .anyMatch(violation -> "CURRENCY_UNSUPPORTED".equals(violation.code())));
  }

  @Test
  void currencyHelpersNormalizeAcceptAndParseNgnOnlyPolicy() {
    assertEquals("NGN", CurrencyCodes.normalize(" ngn "));
    assertEquals(Contribution.Currency.NGN, CurrencyCodes.parse("ngn"));
    assertEquals(Contribution.Currency.GBP, CurrencyCodes.parse("gbp"));
    assertThrows(IllegalArgumentException.class, () -> CurrencyCodes.parse("EUR"));
    assertThrows(IllegalArgumentException.class, () -> CurrencyCodes.parse(null));
    assertTrue(CurrencyCodes.isAccepted("ngn"));
    assertFalse(CurrencyCodes.isAccepted("USD"));
    assertFalse(CurrencyCodes.isAccepted(null));
  }

  @Test
  void virtualAccountReplayOfStoredNonNgnReturnsRecordedAccount() {
    VirtualAccountService.InMemoryIssuanceStore store =
        new VirtualAccountService.InMemoryIssuanceStore();
    VirtualAccountService.VirtualAccount stored = new VirtualAccountService.VirtualAccount(
        "0123456789", "Example Bank", 5_000L, "USD", "ref-usd", 11L);
    store.claim("ref-usd", () -> new VirtualAccountService.Issuance(
        stored, Instant.now().plusSeconds(60)));
    VirtualAccountService.Gateway gateway = mock(VirtualAccountService.Gateway.class);

    assertEquals(stored, new VirtualAccountService(gateway, store)
        .issue(7L, 11L, 5_000L, "USD", "ref-usd"));
    verifyNoInteractions(gateway);
  }
}
