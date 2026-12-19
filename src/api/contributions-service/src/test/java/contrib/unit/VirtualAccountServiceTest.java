package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import contrib.config.CurrencyUnsupportedException;
import contrib.service.VirtualAccountService;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// Dedicated virtual-account issuance rules (US4, FR-008). Mockito only.
class VirtualAccountServiceTest {

  private final VirtualAccountService.Gateway gateway = mock(VirtualAccountService.Gateway.class);

  @BeforeEach
  void gatewaySupportsEveryKnownCurrency() {
    when(gateway.supports(anyString())).thenReturn(true);
  }

  @Test
  void constructor_rejectsNullGateway() {
    assertThrows(NullPointerException.class, () -> new VirtualAccountService(null));
  }

  @Test
  void issue_echoesDeterministicGatewayFields() {
    VirtualAccountService accounts = new VirtualAccountService(
        (churchId, contributionId, amountMinor, currency, reference) ->
            new VirtualAccountService.VirtualAccount("0123456789", "Example Bank",
                amountMinor, currency, reference, contributionId));

    VirtualAccountService.VirtualAccount details =
        accounts.issue(7L, 11L, 5000L, "NGN", "ref-001");
    VirtualAccountService.VirtualAccount replay =
        accounts.issue(7L, 11L, 5000L, "NGN", "ref-001");

    assertEquals("0123456789", details.accountNumber());
    assertEquals("Example Bank", details.bankName());
    assertEquals(5000L, details.amountMinor());
    assertEquals("NGN", details.currency());
    assertEquals("ref-001", details.reference());
    assertEquals(11L, details.contributionId());
    assertEquals(details, replay);
  }

  @Test
  void issue_recordsTwentyFourHourExpiry() {
    VirtualAccountService accounts = new VirtualAccountService(gateway);
    when(gateway.request(7L, 11L, 5000L, "NGN", "ref-001")).thenReturn(
        new VirtualAccountService.VirtualAccount("0123456789", "Example Bank",
            5000L, "NGN", "ref-001", 11L));
    Instant before = Instant.now();

    accounts.issue(7L, 11L, 5000L, "NGN", "ref-001");

    Optional<Instant> expiry = accounts.accountExpiresAt("ref-001");
    assertTrue(expiry.isPresent());
    assertFalse(expiry.get().isBefore(before.plus(VirtualAccountService.ACCOUNT_TTL)));
    assertFalse(accounts.isExpired("ref-001", expiry.get().minusSeconds(1)));
    assertTrue(accounts.isExpired("ref-001", expiry.get()));
    assertEquals(Duration.ofHours(24), VirtualAccountService.ACCOUNT_TTL);
  }

  @Test
  void issue_rejectsNonPositiveAmount() {
    VirtualAccountService accounts = new VirtualAccountService(gateway);

    assertThrows(IllegalArgumentException.class,
        () -> accounts.issue(7L, 11L, 0L, "NGN", "ref-001"));
    assertThrows(IllegalArgumentException.class,
        () -> accounts.issue(7L, 11L, -1L, "NGN", "ref-001"));
    verify(gateway, never()).request(any(), any(), anyLong(), any(), any());
  }

  @Test
  void issue_rejectsBlankReference() {
    VirtualAccountService accounts = new VirtualAccountService(gateway);

    assertThrows(IllegalArgumentException.class,
        () -> accounts.issue(7L, 11L, 5000L, "NGN", " "));
    assertThrows(IllegalArgumentException.class,
        () -> accounts.issue(7L, 11L, 5000L, "NGN", ""));
  }

  @Test
  void issue_rejectsUnsupportedCurrency() {
    VirtualAccountService accounts = new VirtualAccountService(gateway);

    assertThrows(IllegalArgumentException.class,
        () -> accounts.issue(7L, 11L, 5000L, "EUR", "ref-001"));
    assertThrows(IllegalArgumentException.class,
        () -> accounts.issue(7L, 11L, 5000L, "BTC", "ref-001"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"GBP", "gbp", "USD", "usd"})
  void issue_rejectsNonNgnEvenWhenRailClaimsSupport(String currency) {
    VirtualAccountService accounts = new VirtualAccountService(gateway);

    CurrencyUnsupportedException ex = assertThrows(CurrencyUnsupportedException.class,
        () -> accounts.issue(7L, 11L, 5000L, currency, "ref-001"));

    assertEquals("currency", ex.fieldName());
    verify(gateway, never()).request(any(), any(), anyLong(), any(), any());
  }

  @Test
  void issue_rejectsGbpWhenRailReportsNgnOnly() {
    VirtualAccountService accounts = new VirtualAccountService(gateway);
    when(gateway.supports("NGN")).thenReturn(true);

    assertThrows(CurrencyUnsupportedException.class,
        () -> accounts.issue(7L, 11L, 5000L, "GBP", "ref-gbp"));
    verify(gateway, never()).request(any(), any(), anyLong(), any(), any());
  }

  @Test
  void issue_rejectsNgnWhenRailDoesNotSupportIt() {
    when(gateway.supports("NGN")).thenReturn(false);
    VirtualAccountService accounts = new VirtualAccountService(gateway);

    assertThrows(CurrencyUnsupportedException.class,
        () -> accounts.issue(7L, 11L, 5000L, "NGN", "ref-001"));
    verify(gateway, never()).request(any(), any(), anyLong(), any(), any());
  }

  @Test
  void requireSupported_rejectsNullAndUnknown() {
    VirtualAccountService accounts = new VirtualAccountService(gateway);

    assertThrows(IllegalArgumentException.class, () -> accounts.requireSupported(null));
    assertThrows(IllegalArgumentException.class, () -> accounts.requireSupported("EUR"));
    assertDoesNotThrow(() -> accounts.requireSupported("ngn"));
  }

  @Test
  void issue_rejectsNullArguments() {
    VirtualAccountService accounts = new VirtualAccountService(gateway);

    assertThrows(NullPointerException.class,
        () -> accounts.issue(null, 11L, 5000L, "NGN", "ref-001"));
    assertThrows(NullPointerException.class,
        () -> accounts.issue(7L, null, 5000L, "NGN", "ref-001"));
    assertThrows(NullPointerException.class,
        () -> accounts.issue(7L, 11L, 5000L, null, "ref-001"));
    assertThrows(NullPointerException.class,
        () -> accounts.issue(7L, 11L, 5000L, "NGN", null));
  }

  @Test
  void issue_gatewayFailurePropagates() {
    VirtualAccountService accounts = new VirtualAccountService(gateway);
    when(gateway.request(7L, 11L, 5000L, "NGN", "ref-001"))
        .thenThrow(new IllegalStateException("gateway down"));

    assertThrows(IllegalStateException.class,
        () -> accounts.issue(7L, 11L, 5000L, "NGN", "ref-001"));
  }

  @Test
  void issue_nullGatewayResultRejected() {
    VirtualAccountService accounts = new VirtualAccountService(gateway);
    when(gateway.request(7L, 11L, 5000L, "NGN", "ref-001")).thenReturn(null);

    assertThrows(NullPointerException.class,
        () -> accounts.issue(7L, 11L, 5000L, "NGN", "ref-001"));
  }

  @Test
  void deactivate_releasesGatewayQuotaAndDropsIssuance() {
    VirtualAccountService accounts = new VirtualAccountService(gateway);
    when(gateway.request(7L, 11L, 5000L, "NGN", "ref-001")).thenReturn(
        new VirtualAccountService.VirtualAccount("0123456789", "Example Bank",
            5000L, "NGN", "ref-001", 11L));
    accounts.issue(7L, 11L, 5000L, "NGN", "ref-001");

    accounts.deactivate("ref-001");

    verify(gateway).deactivate("ref-001");
    assertTrue(accounts.accountExpiresAt("ref-001").isEmpty());
    assertFalse(accounts.isExpired("ref-001", Instant.now().plus(Duration.ofDays(2))));
  }

  @Test
  void deactivate_rejectsNullReference() {
    VirtualAccountService accounts = new VirtualAccountService(gateway);

    assertThrows(NullPointerException.class, () -> accounts.deactivate(null));
  }

  @Test
  void deactivate_dropsIssuanceEvenWhenGatewayFailsAndReleaseAbsorbs() {
    VirtualAccountService accounts = new VirtualAccountService(gateway);
    when(gateway.request(7L, 11L, 5000L, "NGN", "ref-001")).thenReturn(
        new VirtualAccountService.VirtualAccount("0123456789", "Example Bank",
            5000L, "NGN", "ref-001", 11L));
    accounts.issue(7L, 11L, 5000L, "NGN", "ref-001");
    doThrow(new IllegalStateException("gateway down")).when(gateway).deactivate("ref-001");

    assertThrows(IllegalStateException.class, () -> accounts.deactivate("ref-001"));
    assertTrue(accounts.accountExpiresAt("ref-001").isEmpty());
    assertDoesNotThrow(() -> accounts.release("ref-001"));
    verify(gateway, times(1 + VirtualAccountService.RELEASE_ATTEMPTS)).deactivate("ref-001");
  }

  @Test
  void release_retriesDeactivateThenAbsorbs() {
    VirtualAccountService accounts = new VirtualAccountService(gateway);
    doThrow(new IllegalStateException("gateway down")).when(gateway).deactivate("ref-001");

    assertDoesNotThrow(() -> accounts.release("ref-001"));

    verify(gateway, times(VirtualAccountService.RELEASE_ATTEMPTS)).deactivate("ref-001");
  }

  @Test
  void release_skipsBlankReferencesAndAbsorbsGatewayFaults() {
    VirtualAccountService accounts = new VirtualAccountService(gateway);
    doThrow(new IllegalStateException("gateway down")).when(gateway).deactivate("ref-001");

    accounts.release(null);
    accounts.release(" ");
    verify(gateway, never()).deactivate(any());

    assertDoesNotThrow(() -> accounts.release("ref-001"));
    verify(gateway, times(VirtualAccountService.RELEASE_ATTEMPTS)).deactivate("ref-001");
  }

  @Test
  void accountExpiresAt_unknownReferenceIsEmpty() {
    VirtualAccountService accounts = new VirtualAccountService(gateway);

    assertTrue(accounts.accountExpiresAt("ref-unknown").isEmpty());
    assertThrows(NullPointerException.class, () -> accounts.accountExpiresAt(null));
  }

  @Test
  void isExpired_rejectsNullsAndUnknownReference() {
    VirtualAccountService accounts = new VirtualAccountService(gateway);

    assertFalse(accounts.isExpired("ref-unknown", Instant.now()));
    assertThrows(NullPointerException.class, () -> accounts.isExpired(null, Instant.now()));
    assertThrows(NullPointerException.class, () -> accounts.isExpired("ref-unknown", null));
  }

  @Test
  void issue_replayReturnsRecordedAccountWithoutSecondGatewayCall() {
    VirtualAccountService accounts = new VirtualAccountService(gateway);
    when(gateway.request(7L, 11L, 5000L, "NGN", "ref-001")).thenReturn(account());

    VirtualAccountService.VirtualAccount first =
        accounts.issue(7L, 11L, 5000L, "NGN", "ref-001");
    VirtualAccountService.VirtualAccount replay =
        accounts.issue(7L, 11L, 5000L, "NGN", "ref-001");

    assertEquals(first, replay);
    verify(gateway, times(1)).request(7L, 11L, 5000L, "NGN", "ref-001");
  }

  @Test
  void issue_afterDeactivateRequestsFreshAccount() {
    VirtualAccountService accounts = new VirtualAccountService(gateway);
    when(gateway.request(7L, 11L, 5000L, "NGN", "ref-001")).thenReturn(account());

    accounts.issue(7L, 11L, 5000L, "NGN", "ref-001");
    accounts.deactivate("ref-001");
    accounts.issue(7L, 11L, 5000L, "NGN", "ref-001");

    verify(gateway, times(2)).request(7L, 11L, 5000L, "NGN", "ref-001");
  }

  private static VirtualAccountService.VirtualAccount account() {
    return new VirtualAccountService.VirtualAccount("0123456789", "Example Bank",
        5000L, "NGN", "ref-001", 11L);
  }
}
