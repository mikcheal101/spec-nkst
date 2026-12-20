package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import contrib.config.ContributionPagingProperties;
import contrib.config.ErrorHandler;
import contrib.controller.ContributionController;
import contrib.domain.Contribution;
import contrib.domain.ContributionChannel;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionHistoryQuery;
import contrib.repository.ContributionRepository;
import contrib.service.BankTransferService;
import contrib.service.ContributionService;
import contrib.service.ReceiptService;
import contrib.service.VirtualAccountService;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.TestingAuthenticationToken;

// Channel routing: DVA creates a bank-transfer intent, checkout initializes the
// hosted page, and the submit reply carries checkoutUrl only for checkout.
class ContributionControllerChannelTest {

  private ContributionService contributions;
  private BankTransferService transfers;
  private ContributionController controller;
  private TestingAuthenticationToken member;

  @BeforeEach
  void setUp() {
    contributions = mock(ContributionService.class);
    transfers = mock(BankTransferService.class);
    controller = new ContributionController(contributions, transfers,
        mock(ContributionCategoryRepository.class), mock(ContributionRepository.class),
        mock(ContributionHistoryQuery.class), mock(ReceiptService.class),
        mock(ContributionPagingProperties.class));
    member = new TestingAuthenticationToken("member-1", null, "ROLE_MEMBER_1");
    member.setAuthenticated(true);
  }

  @Test
  void dedicatedVirtualAccountCreatesTransferIntentWithoutCheckout() {
    Contribution row = contribution(ContributionChannel.DEDICATED_VIRTUAL_ACCOUNT);
    VirtualAccountService.VirtualAccount account = new VirtualAccountService.VirtualAccount(
        "0123456789", "Wema Bank", "Member One", 5_000L, "NGN", "c-ref", 11L);
    when(transfers.submitBankTransfer(any()))
        .thenReturn(new BankTransferService.BankTransferResult(row, account, false));

    ResponseEntity<Map<String, Object>> reply = controller.submit("key-dva",
        Map.of("category_id", 3, "amountMinor", 5_000, "currency", "NGN",
            "channel", "DEDICATED_VIRTUAL_ACCOUNT"), member, null, new MockHttpServletRequest());

    assertEquals(201, reply.getStatusCode().value());
    assertEquals("11", reply.getBody().get("id"));
    assertEquals("DEDICATED_VIRTUAL_ACCOUNT", reply.getBody().get("channel"));
    assertNotNull(reply.getBody().get("createdAt"));
    assertNull(reply.getBody().get("checkoutUrl"));
    @SuppressWarnings("unchecked")
    Map<String, Object> accountBody = (Map<String, Object>) reply.getBody().get("account");
    assertEquals("0123456789", accountBody.get("accountNumber"));
    assertEquals("Wema Bank", accountBody.get("bankName"));
    assertEquals("Member One", accountBody.get("accountName"));
    verify(contributions, never()).submit(any());
  }

  @Test
  void checkoutCarriesGatewayUrlAndCheckoutChannel() {
    Contribution row = contribution(ContributionChannel.PAYSTACK_CHECKOUT);
    when(contributions.submit(any()))
        .thenReturn(new ContributionService.SubmitResult(row, "https://pay.test/x", false));

    ResponseEntity<Map<String, Object>> reply = controller.submit("key-checkout",
        Map.of("category_id", 3, "amountMinor", 5_000, "currency", "NGN",
            "channel", "PAYSTACK_CHECKOUT"), member, null, new MockHttpServletRequest());

    assertEquals(201, reply.getStatusCode().value());
    assertEquals("PAYSTACK_CHECKOUT", reply.getBody().get("channel"));
    assertEquals("https://pay.test/x", reply.getBody().get("checkoutUrl"));
    verify(transfers, never()).submitBankTransfer(any());
  }

  @Test
  void absentChannelDefaultsToCheckout() {
    Contribution row = contribution(ContributionChannel.PAYSTACK_CHECKOUT);
    when(contributions.submit(any()))
        .thenReturn(new ContributionService.SubmitResult(row, "https://pay.test/y", false));

    ResponseEntity<Map<String, Object>> reply = controller.submit("key-default",
        Map.of("category_id", 3, "amountMinor", 5_000, "currency", "NGN"),
        member, null, new MockHttpServletRequest());

    assertEquals("https://pay.test/y", reply.getBody().get("checkoutUrl"));
  }

  @Test
  void unknownChannelIsRejected() {
    ErrorHandler.ValidationFailedException ex = assertThrows(
        ErrorHandler.ValidationFailedException.class,
        () -> controller.submit("key-bad", Map.of("category_id", 3, "amountMinor", 5_000,
            "currency", "NGN", "channel", "CASH"), member, null, new MockHttpServletRequest()));

    assertEquals("channel", ex.fieldName());
  }

  private static Contribution contribution(ContributionChannel channel) {
    Contribution row = new Contribution(1L, 3L, 1L, 5_000L,
        Contribution.Currency.NGN, "key", "c-ref", channel);
    org.springframework.test.util.ReflectionTestUtils.setField(row, "id", 11L);
    return row;
  }
}
