package contrib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import contrib.config.CurrencyUnsupportedException;
import contrib.config.ErrorHandler;
import contrib.gateway.CheckoutGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// Checkout capability gate plus coded fault mapping around the gateway port.
class CheckoutClientTest {

  private CheckoutGateway gateway;
  private CheckoutClient client;

  @BeforeEach
  void setUp() {
    gateway = mock(CheckoutGateway.class);
    when(gateway.supports(anyString())).thenReturn(true);
    client = new CheckoutClient(gateway);
  }

  @Test
  void initializeRejectsCurrencyTheCheckoutCannotCarry() {
    when(gateway.supports("GBP")).thenReturn(false);

    CurrencyUnsupportedException ex = assertThrows(CurrencyUnsupportedException.class,
        () -> client.initialize("a@b.test", 5000L, "GBP", "ref", "corr"));

    assertEquals("GBP", ex.currency());
    verify(gateway, never()).initialize(anyString(), anyLong(), anyString(), anyString(),
        anyMap(), anyString());
  }

  @Test
  void initializeReturnsAuthorizationUrl() {
    when(gateway.initialize("a@b.test", 5000L, "NGN", "ref", java.util.Map.of(), "corr"))
        .thenReturn(new PaystackClient.InitializeResult("https://pay.test/x", "gw-ref"));

    assertEquals("https://pay.test/x",
        client.initialize("a@b.test", 5000L, "NGN", "ref", "corr"));
  }

  @Test
  void initializeRethrowsValidationAndWrapsRuntime() {
    ErrorHandler.ValidationFailedException failure =
        new ErrorHandler.ValidationFailedException("gateway");
    when(gateway.initialize(anyString(), anyLong(), anyString(), anyString(), anyMap(),
        anyString())).thenThrow(failure);
    assertSame(failure, assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> client.initialize("a@b.test", 5000L, "NGN", "ref", "corr")));

    doThrow(new IllegalStateException("down")).when(gateway).initialize(anyString(), anyLong(),
        anyString(), anyString(), anyMap(), anyString());
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> client.initialize("a@b.test", 5000L, "NGN", "ref", "corr"));
  }

  @Test
  void verifyMapsTheSameFaults() {
    PaystackClient.Verification ok = new PaystackClient.Verification(true, 5000L, "NGN");
    when(gateway.verify("ref", "corr")).thenReturn(ok);
    assertSame(ok, client.verify("ref", "corr"));

    ErrorHandler.ValidationFailedException failure =
        new ErrorHandler.ValidationFailedException("gateway");
    when(gateway.verify("ref", "corr")).thenThrow(failure);
    assertSame(failure, assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> client.verify("ref", "corr")));

    doThrow(new IllegalStateException("down")).when(gateway).verify("ref", "corr");
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> client.verify("ref", "corr"));
  }
}
