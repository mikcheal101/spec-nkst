package contrib.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import contrib.gateway.PaystackCheckoutAdapter;
import org.junit.jupiter.api.Test;

// Hosted checkout capability follows the NGN-only runtime decision.
class PaystackCheckoutAdapterTest {

  private final PaystackCheckoutAdapter adapter =
      new PaystackCheckoutAdapter(mock(PaystackClient.class));

  @Test
  void supportsOnlyNgnInAnyCase() {
    assertTrue(adapter.supports("NGN"));
    assertTrue(adapter.supports("ngn"));
    assertFalse(adapter.supports("GBP"));
    assertFalse(adapter.supports("USD"));
    assertFalse(adapter.supports(null));
    assertFalse(adapter.supports("  "));
  }
}
