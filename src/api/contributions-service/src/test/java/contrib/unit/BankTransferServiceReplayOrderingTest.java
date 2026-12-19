package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import contrib.config.ErrorHandler;
import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.messaging.OutboxRelay;
import contrib.repository.ContributionAuditEventRepository;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import contrib.service.BankTransferService;
import contrib.service.BankTransferService.BankTransferCommand;
import contrib.service.BankTransferService.BankTransferResult;
import contrib.service.IdempotencyService;
import contrib.service.VirtualAccountService;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// The bank-transfer rail also replays a stored intent before the NGN-only
// policy, so a legacy USD/GBP row is returned instead of being re-rejected.
class BankTransferServiceReplayOrderingTest {

  private ContributionCategoryRepository categories;
  private IdempotencyService idempotency;
  private VirtualAccountService accounts;
  private BankTransferService service;

  @BeforeEach
  void setUp() {
    categories = mock(ContributionCategoryRepository.class);
    idempotency = mock(IdempotencyService.class);
    accounts = mock(VirtualAccountService.class);
    service = new BankTransferService(mock(ContributionRepository.class), categories,
        mock(ContributionAuditEventRepository.class), idempotency, mock(OutboxRelay.class),
        accounts);
  }

  @Test
  void storedUsdIntentReplaysBeforeTheNgnOnlyPolicy() {
    Contribution stored = new Contribution(7L, 3L, 9L, 5_000L,
        Contribution.Currency.USD, "key-1", "ref-1");
    when(idempotency.findExisting(7L, 9L, "key-1")).thenReturn(Optional.of(stored));
    when(idempotency.replayOrThrow(eq(7L), eq("key-1"),
        any(IdempotencyService.Attempt.class), any())).thenReturn(Optional.of(stored));
    when(accounts.issue(anyLong(), anyLong(), anyLong(), anyString(), anyString()))
        .thenReturn(new VirtualAccountService.VirtualAccount(
            "0123456789", "Example Bank", 5_000L, "USD", "ref-1", 11L));

    BankTransferResult result = service.submitBankTransfer(new BankTransferCommand(
        7L, 3L, 9L, 5_000L, "USD", "key-1", "member-1", "corr-1"));

    assertTrue(result.replayed());
    assertSame(stored, result.contribution());
    verifyNoInteractions(categories);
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
}
