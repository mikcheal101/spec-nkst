package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import contrib.domain.Contribution;
import contrib.domain.ContributionAuditEvent;
import contrib.domain.PaymentReconciliation;
import contrib.messaging.OutboxRelay;
import contrib.repository.ContributionAuditEventRepository;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import contrib.repository.PaymentReconciliationRepository;
import contrib.service.ContributionService;
import contrib.service.ContributionService.SettleCommand;
import contrib.service.IdempotencyService;
import contrib.gateway.CheckoutGateway;
import contrib.service.PaystackClient;
import contrib.service.VirtualAccountService;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

// Settlement releases the dedicated virtual account on success and failure.
class ContributionServiceSettlementReleaseTest {

  private static final long CHURCH = 7L;
  private static final String REF = "ref-1";
  private static final String EVENT = "evt-1";
  private static final String CORR = "corr-1";

  private ContributionRepository contributions;
  private ContributionCategoryRepository categories;
  private PaymentReconciliationRepository reconciliations;
  private ContributionAuditEventRepository audits;
  private IdempotencyService idempotency;
  private OutboxRelay outbox;
  private CheckoutGateway gateway;
  private VirtualAccountService accounts;
  private ContributionService service;

  @BeforeEach
  void setUp() {
    contributions = mock(ContributionRepository.class);
    categories = mock(ContributionCategoryRepository.class);
    reconciliations = mock(PaymentReconciliationRepository.class);
    audits = mock(ContributionAuditEventRepository.class);
    idempotency = mock(IdempotencyService.class);
    outbox = mock(OutboxRelay.class);
    gateway = mock(CheckoutGateway.class);
    accounts = mock(VirtualAccountService.class);
    service = new ContributionService(contributions, categories, reconciliations, audits,
        idempotency, outbox, gateway, accounts);
  }

  @Test
  void settleSuccessReleasesVirtualAccount() {
    Contribution row = persisted();
    stubMatch(row);
    when(gateway.verify(REF, CORR)).thenReturn(new PaystackClient.Verification(true, 5_000L, "NGN"));

    service.settle(settle(true));

    assertEquals(Contribution.Status.SETTLED, row.getStatus());
    verify(accounts).release(REF);
  }

  @Test
  void settleFailureReleasesVirtualAccount() {
    Contribution row = persisted();
    stubMatch(row);
    when(gateway.verify(REF, CORR)).thenReturn(new PaystackClient.Verification(true, 5_000L, "NGN"));

    service.settle(settle(false));

    assertEquals(Contribution.Status.FAILED, row.getStatus());
    verify(accounts).release(REF);
  }

  @Test
  void repeatedWebhookReleasesOnlyOnTheFirstTransition() {
    Contribution row = persisted();
    when(reconciliations.findByChurchIdAndGatewayEventId(CHURCH, EVENT))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(new PaymentReconciliation(CHURCH, 11L, REF, EVENT,
            PaymentReconciliation.MatchResult.MATCHED, null, Instant.now(), Instant.now())));
    when(contributions.findByChurchIdAndGatewayReference(CHURCH, REF)).thenReturn(Optional.of(row));
    when(contributions.findByChurchIdAndId(CHURCH, 11L)).thenReturn(Optional.of(row));
    when(gateway.verify(REF, CORR)).thenReturn(new PaystackClient.Verification(true, 5_000L, "NGN"));

    service.settle(settle(true));
    service.settle(settle(true));

    verify(accounts, times(1)).release(REF);
  }

  @Test
  void alreadySettledContributionDoesNotReleaseAgain() {
    Contribution row = persisted();
    row.transitionTo(Contribution.Status.SETTLED);
    stubMatch(row);
    when(gateway.verify(REF, CORR)).thenReturn(new PaystackClient.Verification(true, 5_000L, "NGN"));

    service.settle(settle(true));

    verify(accounts, never()).release(any());
  }

  @Test
  void releaseFaultNeverRollsBackSettlement() {
    Contribution row = persisted();
    stubMatch(row);
    when(gateway.verify(REF, CORR)).thenReturn(new PaystackClient.Verification(true, 5_000L, "NGN"));
    VirtualAccountService failing = new VirtualAccountService(
        (churchId, contributionId, amountMinor, currency, reference) -> null) {
      @Override
      public void deactivate(String reference) {
        throw new IllegalStateException("gateway down");
      }
    };
    ContributionService resilient = new ContributionService(contributions, categories,
        reconciliations, audits, idempotency, outbox, gateway, failing);

    resilient.settle(settle(true));

    assertEquals(Contribution.Status.SETTLED, row.getStatus());
    verify(contributions).save(row);
    verify(outbox).publishAfterCommit(eq("settled"), any(ContributionAuditEvent.class),
        any(), eq(CORR));
  }

  @Test
  void settleLockRaceIsRetryable() {
    Contribution row = persisted();
    stubMatch(row);
    when(gateway.verify(REF, CORR)).thenReturn(new PaystackClient.Verification(true, 5_000L, "NGN"));
    doThrow(new org.springframework.orm.ObjectOptimisticLockingFailureException(
        Contribution.class, 11L)).when(contributions).save(row);

    assertThrows(contrib.config.ErrorHandler.RetryableFaultException.class,
        () -> service.settle(settle(true)));
    verify(outbox, never()).publishAfterCommit(any(), any(), any(), any());
  }

  private void stubMatch(Contribution row) {
    when(reconciliations.findByChurchIdAndGatewayEventId(CHURCH, EVENT)).thenReturn(Optional.empty());
    when(contributions.findByChurchIdAndGatewayReference(CHURCH, REF)).thenReturn(Optional.of(row));
    when(audits.save(any(ContributionAuditEvent.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  private static Contribution persisted() {
    Contribution row = new Contribution(CHURCH, 3L, 9L, 5_000L, Contribution.Currency.NGN,
        "key-1", REF);
    ReflectionTestUtils.setField(row, "id", 11L);
    return row;
  }

  private static SettleCommand settle(boolean success) {
    return new SettleCommand(CHURCH, EVENT, REF, 5_000L, "NGN", success, "member-9", CORR);
  }
}
