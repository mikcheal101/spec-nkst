package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import contrib.config.VirtualAccountUnavailableException;
import contrib.service.InMemoryIssuanceStore;
import contrib.service.VirtualAccountService;
import contrib.service.VirtualAccountService.Issuance;
import contrib.service.VirtualAccountService.VirtualAccount;
import java.time.Instant;
import org.junit.jupiter.api.Test;

// Replaying one persisted intent never re-applies the new-submission currency
// policy: a recorded issuance wins, a lost non-NGN issuance is a precise 409,
// and only a genuinely gone NGN issuance is re-requested from the gateway.
class VirtualAccountReplayTest {

  private final VirtualAccountService.Gateway gateway = mock(VirtualAccountService.Gateway.class);

  @Test
  void storeHitReturnsRecordedNonNgnAccountWithoutAnyPolicy() {
    InMemoryIssuanceStore store = new InMemoryIssuanceStore();
    VirtualAccount stored = account("USD", "ref-usd");
    store.claim("ref-usd", () -> new Issuance(stored, Instant.now().plusSeconds(60)));

    VirtualAccount replay = new VirtualAccountService(gateway, store)
        .replay(7L, 11L, 5_000L, "USD", "ref-usd");

    assertEquals(stored, replay);
    verifyNoInteractions(gateway);
  }

  @Test
  void storeMissForNonNgnReportsUnavailableInsteadOfCurrencyRejection() {
    VirtualAccountService accounts = new VirtualAccountService(gateway, new InMemoryIssuanceStore());

    assertThrows(VirtualAccountUnavailableException.class,
        () -> accounts.replay(7L, 11L, 5_000L, "USD", "ref-usd"));
    verify(gateway, never()).request(any(), any(), anyLong(), any(), any());
  }

  @Test
  void storeMissForNgnReissuesThroughTheGateway() {
    when(gateway.supports("NGN")).thenReturn(true);
    VirtualAccount issued = account("NGN", "ref-ngn");
    when(gateway.request(7L, 11L, 5_000L, "NGN", "ref-ngn")).thenReturn(issued);
    VirtualAccountService accounts = new VirtualAccountService(gateway, new InMemoryIssuanceStore());

    assertEquals(issued, accounts.replay(7L, 11L, 5_000L, "NGN", "ref-ngn"));
    verify(gateway).request(7L, 11L, 5_000L, "NGN", "ref-ngn");
  }

  @Test
  void storeMissForNgnOnUnsupportedRailReportsUnavailable() {
    when(gateway.supports("NGN")).thenReturn(false);
    VirtualAccountService accounts = new VirtualAccountService(gateway, new InMemoryIssuanceStore());

    assertThrows(VirtualAccountUnavailableException.class,
        () -> accounts.replay(7L, 11L, 5_000L, "NGN", "ref-ngn"));
    verify(gateway, never()).request(any(), any(), anyLong(), any(), any());
  }

  @Test
  void replayRejectsNullCurrencyAndReference() {
    VirtualAccountService accounts = new VirtualAccountService(gateway, new InMemoryIssuanceStore());

    assertThrows(NullPointerException.class,
        () -> accounts.replay(7L, 11L, 5_000L, null, "ref-1"));
    assertThrows(NullPointerException.class,
        () -> accounts.replay(7L, 11L, 5_000L, "NGN", null));
  }

  @Test
  void storeMissForBlankCurrencyReportsUnavailable() {
    VirtualAccountService accounts = new VirtualAccountService(gateway, new InMemoryIssuanceStore());

    assertThrows(VirtualAccountUnavailableException.class,
        () -> accounts.replay(7L, 11L, 5_000L, " ", "ref-1"));
  }

  private static VirtualAccount account(String currency, String reference) {
    return new VirtualAccount("0123456789", "Example Bank", 5_000L, currency, reference, 11L);
  }
}
