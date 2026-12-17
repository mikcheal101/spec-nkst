package contrib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import contrib.config.ErrorHandler;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

// T062: Paystack dedicated-account adapter behind the VirtualAccountService port.
class BankTransferGatewayConfigTest {

  private final PaystackClient paystack = mock(PaystackClient.class);

  @Test
  void gatewayAssignsAccountAndEchoesContributionFields() {
    when(paystack.assignDedicatedAccount(any(), eq("test-bank"), eq("ref-001")))
        .thenReturn(new PaystackClient.DedicatedAccount("0123456789", "Wema Bank", "Member Test"));
    VirtualAccountService.Gateway gateway = gateway("member@example.test", "test-bank");

    VirtualAccountService.VirtualAccount account =
        gateway.request(7L, 11L, 5000L, "NGN", "ref-001");

    assertEquals("0123456789", account.accountNumber());
    assertEquals("Wema Bank", account.bankName());
    assertEquals(5000L, account.amountMinor());
    assertEquals("NGN", account.currency());
    assertEquals("ref-001", account.reference());
    assertEquals(11L, account.contributionId());
    ArgumentCaptor<PaystackClient.DedicatedCustomer> customer =
        ArgumentCaptor.forClass(PaystackClient.DedicatedCustomer.class);
    verify(paystack).assignDedicatedAccount(customer.capture(), eq("test-bank"), eq("ref-001"));
    assertEquals("member@example.test", customer.getValue().email());
    assertEquals("Jane", customer.getValue().firstName());
    assertEquals("Doe", customer.getValue().lastName());
    assertEquals("+2348000000000", customer.getValue().phone());
    assertEquals("NG", customer.getValue().country());
    gateway.deactivate("ref-001");
  }

  @Test
  void gatewayFailsClosedWhenIdentityIsMissing() {
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> gateway("", "test-bank").request(7L, 11L, 5000L, "NGN", "ref-001"));
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> gateway(null, "test-bank").request(7L, 11L, 5000L, "NGN", "ref-001"));
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> gateway("member@example.test", "").request(7L, 11L, 5000L, "NGN", "ref-001"));
  }

  private VirtualAccountService.Gateway gateway(String email, String preferredBank) {
    return BankTransferService.BankTransferGatewayConfig.bankTransferGateway(
        paystack, preferredBank, email, "Jane", "Doe", "+2348000000000", "NG");
  }
}
