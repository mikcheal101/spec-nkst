package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import contrib.config.ErrorHandler;
import contrib.config.VirtualAccountUnavailableException;
import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.domain.ContributionChannel;
import contrib.messaging.OutboxRelay;
import contrib.repository.ContributionAuditEventRepository;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import contrib.service.BankTransferService;
import contrib.service.BankTransferService.BankTransferCommand;
import contrib.service.BankTransferService.BankTransferResult;
import contrib.service.IdempotencyService;
import contrib.service.InMemoryIssuanceStore;
import contrib.service.VirtualAccountService;
import contrib.service.VirtualAccountService.Issuance;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// The bank-transfer rail replays a stored intent before the NGN-only policy:
// a recorded issuance is returned, and a lost non-NGN issuance is a precise
// 409 instead of a currency 422.
class BankTransferServiceReplayOrderingTest {

  private ContributionCategoryRepository categories;
  private IdempotencyService idempotency;
  private VirtualAccountService.Gateway gateway;
  private InMemoryIssuanceStore store;
  private VirtualAccountService accounts;
  private BankTransferService service;

  @BeforeEach
  void setUp() {
    categories = mock(ContributionCategoryRepository.class);
    idempotency = mock(IdempotencyService.class);
    gateway = mock(VirtualAccountService.Gateway.class);
    store = new InMemoryIssuanceStore();
    accounts = spy(new VirtualAccountService(gateway, store));
    service = new BankTransferService(mock(ContributionRepository.class), categories,
        mock(ContributionAuditEventRepository.class), idempotency, mock(OutboxRelay.class),
        accounts);
  }

  @Test
  void storedUsdIntentWithRecordedIssuanceReplaysItBeforeTheNgnOnlyPolicy() {
    Contribution stored = storedUsdIntent();
    stubReplay(stored);
    VirtualAccountService.VirtualAccount issued = new VirtualAccountService.VirtualAccount(
        "0123456789", "Example Bank", 5_000L, "USD", "ref-1", 11L);
    store.claim("ref-1", () -> new Issuance(issued, Instant.now().plusSeconds(60)));

    BankTransferResult result = service.submitBankTransfer(usdCommand());

    assertTrue(result.replayed());
    assertEquals(issued, result.account());
    verifyNoInteractions(gateway);
    verifyNoInteractions(categories);
  }

  @Test
  void storedUsdIntentWithLostIssuanceReportsUnavailableNotCurrency422() {
    stubReplay(storedUsdIntent());

    assertThrows(VirtualAccountUnavailableException.class,
        () -> service.submitBankTransfer(usdCommand()));
    verify(gateway, never()).request(any(), any(), anyLong(), any(), any());
  }

  @Test
  void unavailableReplayNeverReleasesOrDeactivatesTheAccount() {
    stubReplay(storedUsdIntent());

    assertThrows(VirtualAccountUnavailableException.class,
        () -> service.submitBankTransfer(usdCommand()));

    verify(accounts, never()).release(any());
    verify(accounts, never()).deactivate(any());
    verify(gateway, never()).deactivate(any());
  }

  @Test
  void missingKeySkipsLookupAndStillFailsValidation() {
    when(categories.findByChurchIdAndId(7L, 3L)).thenReturn(Optional.of(
        new ContributionCategory(7L, "Tithe", ContributionCategory.CategoryType.TITHE,
            ContributionCategory.Currency.NGN, true, null, null)));

    ErrorHandler.ValidationFailedException ex = assertThrows(
        ErrorHandler.ValidationFailedException.class, () -> service.submitBankTransfer(
            new BankTransferCommand(7L, 3L, 9L, 5_000L, "NGN", null, "member-1", "corr-1")));

    assertEquals("idempotencyKey", ex.fieldName());
    verify(idempotency, never()).findExisting(any(), any(), any());
  }

  private void stubReplay(Contribution stored) {
    when(idempotency.findExisting(7L, 9L, "key-1")).thenReturn(Optional.of(stored));
    when(idempotency.replayOrThrow(eq(7L), eq("key-1"),
        any(IdempotencyService.Attempt.class), any())).thenReturn(Optional.of(stored));
  }

  private static Contribution storedUsdIntent() {
    return new Contribution(7L, 3L, 9L, 5_000L, Contribution.Currency.USD, "key-1", "ref-1",
        ContributionChannel.DEDICATED_VIRTUAL_ACCOUNT);
  }

  private static BankTransferCommand usdCommand() {
    return new BankTransferCommand(7L, 3L, 9L, 5_000L, "USD", "key-1", "member-1", "corr-1");
  }
}
