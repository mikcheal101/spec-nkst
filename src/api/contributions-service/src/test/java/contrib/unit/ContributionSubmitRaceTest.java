package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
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

import contrib.config.ErrorHandler;
import contrib.domain.Contribution;
import contrib.domain.ContributionAuditEvent;
import contrib.domain.ContributionCategory;
import contrib.messaging.OutboxRelay;
import contrib.repository.ContributionAuditEventRepository;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import contrib.repository.PaymentReconciliationRepository;
import contrib.service.ContributionService;
import contrib.service.ContributionService.SubmitCommand;
import contrib.service.IdempotencyService;
import contrib.gateway.CheckoutGateway;
import contrib.service.PaystackClient;
import contrib.service.VirtualAccountService;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

// Submit claim race: unique violation reloads, same payload replays, changed payload 409s.
class ContributionSubmitRaceTest {

  private ContributionRepository contributions;
  private ContributionCategoryRepository categories;
  private IdempotencyService idempotency;
  private OutboxRelay outbox;
  private CheckoutGateway gateway;
  private ContributionService service;

  @BeforeEach
  void setUp() {
    contributions = mock(ContributionRepository.class);
    categories = mock(ContributionCategoryRepository.class);
    PaymentReconciliationRepository reconciliations = mock(PaymentReconciliationRepository.class);
    ContributionAuditEventRepository audits = mock(ContributionAuditEventRepository.class);
    idempotency = mock(IdempotencyService.class);
    outbox = mock(OutboxRelay.class);
    gateway = mock(CheckoutGateway.class);
    service = new ContributionService(contributions, categories, reconciliations, audits,
        idempotency, outbox, gateway, mock(VirtualAccountService.class));
    when(categories.findByChurchIdAndId(7L, 3L)).thenReturn(Optional.of(activeCategory()));
    when(idempotency.findExisting(7L, 9L, "key-1")).thenReturn(Optional.empty());
  }

  private static ContributionCategory activeCategory() {
    return new ContributionCategory(7L, "Tithe", ContributionCategory.CategoryType.TITHE,
        ContributionCategory.Currency.NGN, true, 100L, 100_000L);
  }

  private static Contribution original() {
    return new Contribution(7L, 3L, 9L, 5_000L, Contribution.Currency.NGN, "key-1", "ref-1");
  }

  private static SubmitCommand command() {
    return new SubmitCommand(7L, 3L, 9L, 5_000L, "NGN", "key-1", "giver@example.test", "m-9", "c-1");
  }

  @Test
  void samePayloadRaceReplaysWithoutSecondGatewayCall() {
    Contribution winner = original();
    when(contributions.save(any(Contribution.class)))
        .thenThrow(new DataIntegrityViolationException("uk_contrib_church_key"));
    when(idempotency.replayOrThrow(any(), anyString(), any(), anyString()))
        .thenReturn(Optional.of(winner));

    ContributionService.SubmitResult result = service.submit(command());

    assertTrue(result.replayed());
    assertSame(winner, result.contribution());
    assertNull(result.checkoutUrl());
    verify(contributions, times(1)).save(any(Contribution.class));
    verify(gateway, never()).initialize(anyString(), anyLong(), anyString(), anyString(), any(), anyString());
  }

  @Test
  void changedPayloadRaceConflictsWithASingleRow() {
    when(contributions.save(any(Contribution.class)))
        .thenThrow(new DataIntegrityViolationException("uk_contrib_church_key"));
    when(idempotency.replayOrThrow(any(), anyString(), any(), anyString()))
        .thenThrow(new ErrorHandler.ReferenceConflictException());

    assertThrows(ErrorHandler.ReferenceConflictException.class, () -> service.submit(command()));
    verify(contributions, times(1)).save(any(Contribution.class));
    verify(gateway, never()).initialize(anyString(), anyLong(), anyString(), anyString(), any(), anyString());
    verify(outbox, never()).publishAfterCommit(any(), any(), any(), any());
  }

  @Test
  void lockRaceOnClaimIsRetryable() {
    when(contributions.save(any(Contribution.class)))
        .thenThrow(new ObjectOptimisticLockingFailureException(Contribution.class, 11L));

    assertThrows(ErrorHandler.RetryableFaultException.class, () -> service.submit(command()));
    verify(gateway, never()).initialize(anyString(), anyLong(), anyString(), anyString(), any(), anyString());
  }

  @Test
  void lockRaceOnSettleTransitionIsRetryable() {
    Contribution row = original();
    PaymentReconciliationRepository reconciliations = mock(PaymentReconciliationRepository.class);
    ContributionService settling = new ContributionService(contributions, categories,
        reconciliations, mock(ContributionAuditEventRepository.class), idempotency, outbox,
        gateway, mock(VirtualAccountService.class));
    when(reconciliations.findByChurchIdAndGatewayEventId(7L, "evt-1"))
        .thenReturn(Optional.empty());
    when(contributions.findByChurchIdAndGatewayReference(7L, "ref-1")).thenReturn(Optional.of(row));
    when(gateway.verify(anyString(), anyString()))
        .thenReturn(new PaystackClient.Verification(true, 5_000L, "NGN"));
    doThrow(new ObjectOptimisticLockingFailureException(Contribution.class, 11L))
        .when(contributions).save(row);

    assertThrows(ErrorHandler.RetryableFaultException.class, () -> settling.settle(
        new ContributionService.SettleCommand(7L, "evt-1", "ref-1", 5_000L, "NGN", true, "m-9", "c-1")));
  }
}
