package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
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
import contrib.service.IdempotencyService;
import contrib.service.VirtualAccountService;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

// Bank-transfer claim race: same payload replays, changed payload 409s, one row only.
class BankTransferIdempotencyRaceTest {

  private ContributionRepository contributions;
  private ContributionCategoryRepository categories;
  private IdempotencyService idempotency;
  private OutboxRelay outbox;
  private VirtualAccountService accounts;
  private BankTransferService service;

  @BeforeEach
  void setUp() {
    contributions = mock(ContributionRepository.class);
    categories = mock(ContributionCategoryRepository.class);
    ContributionAuditEventRepository audits = mock(ContributionAuditEventRepository.class);
    idempotency = mock(IdempotencyService.class);
    outbox = mock(OutboxRelay.class);
    accounts = mock(VirtualAccountService.class);
    service = new BankTransferService(contributions, categories, audits, idempotency, outbox,
        accounts);
    when(categories.findByChurchIdAndId(7L, 3L))
        .thenReturn(Optional.of(new ContributionCategory(7L, "Tithe",
            ContributionCategory.CategoryType.TITHE, ContributionCategory.Currency.NGN,
            true, null, null)));
    when(idempotency.findExisting(7L, 9L, "key-001")).thenReturn(Optional.empty());
  }

  private static BankTransferCommand command() {
    return new BankTransferCommand(7L, 3L, 9L, 5000L, "NGN", "key-001", "member-1", "corr-1");
  }

  @Test
  void samePayloadRaceReplaysIssuingOnce() {
    Contribution winner = new Contribution(7L, 3L, 9L, 5000L, Contribution.Currency.NGN,
        "key-001", "ref-001");
    when(contributions.save(any(Contribution.class)))
        .thenThrow(new DataIntegrityViolationException("uk_contrib_church_key"));
    when(idempotency.replayOrThrow(eq(7L), eq("key-001"), any(), eq("corr-1")))
        .thenReturn(Optional.of(winner));
    when(accounts.replay(any(), any(), anyLong(), anyString(), anyString()))
        .thenReturn(new VirtualAccountService.VirtualAccount("0123456789", "Example Bank",
            5000L, "NGN", "ref-001", 11L));

    BankTransferService.BankTransferResult result = service.submitBankTransfer(command());

    assertTrue(result.replayed());
    assertSame(winner, result.contribution());
    verify(contributions, times(1)).save(any(Contribution.class));
    verify(accounts, times(1)).replay(any(), any(), anyLong(), anyString(), anyString());
    verify(outbox, never()).publishAfterCommit(any(), any(), any(), any());
  }

  @Test
  void changedPayloadRaceConflictsWithASingleRow() {
    when(contributions.save(any(Contribution.class)))
        .thenThrow(new DataIntegrityViolationException("uk_contrib_church_key"));
    when(idempotency.replayOrThrow(eq(7L), eq("key-001"), any(), eq("corr-1")))
        .thenThrow(new ErrorHandler.ReferenceConflictException());

    assertThrows(ErrorHandler.ReferenceConflictException.class,
        () -> service.submitBankTransfer(command()));
    verify(contributions, times(1)).save(any(Contribution.class));
    verify(accounts, never()).replay(anyLong(), anyLong(), anyLong(), anyString(), anyString());
  }
}
