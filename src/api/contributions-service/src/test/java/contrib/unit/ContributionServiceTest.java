package contrib.unit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import contrib.config.ErrorHandler;
import contrib.domain.*;
import contrib.messaging.OutboxRelay;
import contrib.repository.*;
import contrib.service.ContributionService;
import contrib.service.ContributionService.SettleCommand;
import contrib.service.ContributionService.SubmitCommand;
import contrib.service.IdempotencyService;
import contrib.gateway.CheckoutGateway;
import contrib.service.PaystackClient;
import contrib.service.VirtualAccountService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

/** ContributionService submit/settle paths with all seven collaborators mocked. */
class ContributionServiceTest {

  private static final long CHURCH = 7L;
  private static final long CATEGORY = 3L;
  private static final long MEMBER = 9L;
  private static final String KEY = "key-1";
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
    when(gateway.supports(anyString())).thenReturn(true);
    accounts = mock(VirtualAccountService.class);
    service = new ContributionService(contributions, categories, reconciliations, audits,
        idempotency, outbox, gateway, accounts);
  }

  private static ContributionCategory category(boolean active) {
    return new ContributionCategory(CHURCH, "Tithe", ContributionCategory.CategoryType.TITHE,
        ContributionCategory.Currency.NGN, active, 100L, 100_000L);
  }

  private static Contribution contribution(String reference) {
    return new Contribution(CHURCH, CATEGORY, MEMBER, 5_000L, Contribution.Currency.NGN, KEY,
        reference);
  }

  private static Contribution persisted(String reference) {
    Contribution row = contribution(reference);
    ReflectionTestUtils.setField(row, "id", 11L);
    return row;
  }

  private static SubmitCommand submit(String currency, long amount, String email, String actor) {
    return new SubmitCommand(CHURCH, CATEGORY, MEMBER, amount, currency, KEY, email, actor, CORR);
  }

  private static SettleCommand settle(long amount, String currency, boolean success) {
    return new SettleCommand(CHURCH, EVENT, REF, amount, currency, success, "member-9", CORR);
  }

  private ContributionAuditEvent capturedAudit() {
    ArgumentCaptor<ContributionAuditEvent> captor = ArgumentCaptor.forClass(ContributionAuditEvent.class);
    verify(audits).save(captor.capture());
    return captor.getValue();
  }

  private PaymentReconciliation capturedReconciliation() {
    ArgumentCaptor<PaymentReconciliation> captor = ArgumentCaptor.forClass(PaymentReconciliation.class);
    verify(reconciliations).save(captor.capture());
    return captor.getValue();
  }

  private void stubSubmit() {
    when(categories.findByChurchIdAndId(CHURCH, CATEGORY)).thenReturn(Optional.of(category(true)));
    when(idempotency.findExisting(CHURCH, MEMBER, KEY)).thenReturn(Optional.empty());
    when(gateway.initialize(anyString(), anyLong(), anyString(), anyString(), anyMap(),
        anyString())).thenReturn(new PaystackClient.InitializeResult("https://pay.test/1", REF));
    when(contributions.save(any(Contribution.class))).thenAnswer(invocation -> {
      Contribution saved = invocation.getArgument(0);
      ReflectionTestUtils.setField(saved, "id", 42L);
      return saved;
    });
    when(audits.save(any(ContributionAuditEvent.class))).thenAnswer(inv -> inv.getArgument(0));
  }

  private void stubSettleMatch(Contribution row) {
    when(reconciliations.findByChurchIdAndGatewayEventId(CHURCH, EVENT)).thenReturn(Optional.empty());
    when(contributions.findByChurchIdAndGatewayReference(CHURCH, REF)).thenReturn(Optional.of(row));
  }

  @Test
  void submitHappyPathInitializesGatewayAndEmitsPending() {
    stubSubmit();
    ContributionService.SubmitResult result =
        service.submit(submit("NGN", 5_000L, "  giver@example.test ", "member-9"));
    assertFalse(result.replayed());
    assertEquals("https://pay.test/1", result.checkoutUrl());
    assertEquals(Contribution.Status.PENDING, result.contribution().getStatus());
    assertEquals(ContributionChannel.PAYSTACK_CHECKOUT, result.contribution().getChannel());
    verify(gateway).initialize(eq("giver@example.test"), eq(5_000L), eq("NGN"), anyString(),
        anyMap(), eq(CORR));
    ContributionAuditEvent audit = capturedAudit();
    assertEquals("member-9", audit.getActorId());
    assertEquals("pending", audit.getAction());
    assertEquals("SUBMITTED", audit.getReasonCode());
    assertEquals(42L, audit.getEntityId());
  }

  @Test
  void submitRejectsMissingInactiveInvalidAndMismatchedCategories() {
    assertThrows(NullPointerException.class, () -> service.submit(null));
    assertThrows(NullPointerException.class, () -> service.settle(null));
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> service.submit(submit("NGN", 5_000L, null, null)));
    when(categories.findByChurchIdAndId(CHURCH, CATEGORY)).thenReturn(Optional.of(category(false)));
    ResponseStatusException inactive = assertThrows(ResponseStatusException.class,
        () -> service.submit(submit("NGN", 5_000L, null, null)));
    assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, inactive.getStatusCode());
    assertEquals("CATEGORY_INACTIVE", inactive.getReason());
    when(categories.findByChurchIdAndId(CHURCH, CATEGORY)).thenReturn(Optional.of(category(true)));
    ErrorHandler.ValidationFailedException invalid =
        assertThrows(ErrorHandler.ValidationFailedException.class,
            () -> service.submit(submit("NGN", 0L, null, null)));
    assertEquals("amountMinor", invalid.fieldName());
    ResponseStatusException mismatch = assertThrows(ResponseStatusException.class,
        () -> service.submit(submit("USD", 5_000L, null, null)));
    assertEquals("CURRENCY_MISMATCH", mismatch.getReason());
  }

  @Test
  void submitReplaysOrConflictsOnExistingKey() {
    Contribution original = contribution(REF);
    when(categories.findByChurchIdAndId(CHURCH, CATEGORY)).thenReturn(Optional.of(category(true)));
    when(idempotency.findExisting(CHURCH, MEMBER, KEY)).thenReturn(Optional.of(original));
    when(idempotency.replayOrThrow(eq(CHURCH), eq(KEY),
        any(IdempotencyService.Attempt.class), eq(CORR))).thenReturn(Optional.of(original));
    ContributionService.SubmitResult result = service.submit(submit("NGN", 5_000L, null, null));
    assertTrue(result.replayed());
    assertNull(result.checkoutUrl());
    assertSame(original, result.contribution());
    verifyNoInteractions(gateway, contributions, audits, outbox);
    when(idempotency.replayOrThrow(eq(CHURCH), eq(KEY),
        any(IdempotencyService.Attempt.class), eq(CORR))).thenReturn(Optional.empty());
    assertThrows(ErrorHandler.ReferenceConflictException.class,
        () -> service.submit(submit("NGN", 5_000L, null, null)));
  }

  @Test
  void submitMapsGatewayFaults() {
    stubSubmit();
    ErrorHandler.ValidationFailedException failure =
        new ErrorHandler.ValidationFailedException("gateway");
    when(gateway.initialize(anyString(), anyLong(), anyString(), anyString(), anyMap(),
        anyString())).thenThrow(failure);
    assertSame(failure, assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.submit(submit("NGN", 5_000L, null, null))));
    doThrow(new IllegalStateException("down")).when(gateway).initialize(anyString(), anyLong(),
        anyString(), anyString(), anyMap(), anyString());
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> service.submit(submit("NGN", 5_000L, null, null)));
  }

  @Test
  void submitFallsBackForMissingActorAndEmail() {
    stubSubmit();
    service.submit(submit("NGN", 5_000L, null, null));
    service.submit(submit("NGN", 5_000L, "   ", "  "));
    verify(gateway, times(2)).initialize(eq("member-9@church-7.invalid"), anyLong(), anyString(),
        anyString(), anyMap(), anyString());
    ArgumentCaptor<ContributionAuditEvent> captor =
        ArgumentCaptor.forClass(ContributionAuditEvent.class);
    verify(audits, times(2)).save(captor.capture());
    captor.getAllValues().forEach(audit -> assertEquals("system", audit.getActorId()));
  }

  @Test
  void settleDuplicateEventReturnsKnownContributionOrEmpty() {
    Contribution stored = persisted(REF);
    Instant now = Instant.now();
    when(reconciliations.findByChurchIdAndGatewayEventId(CHURCH, EVENT)).thenReturn(Optional.of(
        new PaymentReconciliation(CHURCH, 11L, REF, EVENT,
            PaymentReconciliation.MatchResult.MATCHED, null, now, now)));
    when(contributions.findByChurchIdAndId(CHURCH, 11L)).thenReturn(Optional.of(stored));
    assertSame(stored, service.settle(settle(5_000L, "NGN", true)).orElseThrow());
    verifyNoInteractions(gateway);
    verify(contributions, never()).save(any());
    when(contributions.findByChurchIdAndId(CHURCH, 11L)).thenReturn(Optional.empty());
    assertTrue(service.settle(settle(5_000L, "NGN", true)).isEmpty());
  }
  @Test
  void settleUnmatchedReferenceRecordsUnmatched() {
    when(contributions.findByChurchId(CHURCH)).thenReturn(List.of(contribution("ref-9")));
    assertTrue(service.settle(settle(5_000L, "NGN", true)).isEmpty());
    verifyNoInteractions(gateway);
    PaymentReconciliation row = capturedReconciliation();
    assertEquals(PaymentReconciliation.MatchResult.UNMATCHED, row.getMatchResult());
    assertNull(row.getContributionId());
  }
  @Test
  void settleMismatchesVerificationAmountAndCurrency() {
    stubSettleMatch(contribution(REF));
    when(gateway.verify(REF, CORR)).thenReturn(new PaystackClient.Verification(false, 5_000L, "NGN"));
    assertTrue(service.settle(settle(5_000L, "NGN", true)).isEmpty());
    when(gateway.verify(REF, CORR)).thenReturn(new PaystackClient.Verification(true, 5_000L, "NGN"));
    assertTrue(service.settle(settle(4_000L, "NGN", true)).isEmpty());
    assertTrue(service.settle(settle(5_000L, "USD", true)).isEmpty());
    ArgumentCaptor<PaymentReconciliation> captor =
        ArgumentCaptor.forClass(PaymentReconciliation.class);
    verify(reconciliations, times(3)).save(captor.capture());
    captor.getAllValues().forEach(
        row -> assertEquals(PaymentReconciliation.MatchResult.MISMATCHED, row.getMatchResult()));
    verify(contributions, never()).save(any());
  }

  @Test
  void settleDeclinedMarksContributionFailed() {
    Contribution row = persisted(REF);
    stubSettleMatch(row);
    when(gateway.verify(REF, CORR)).thenReturn(new PaystackClient.Verification(true, 5_000L, "NGN"));
    when(audits.save(any(ContributionAuditEvent.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    Optional<Contribution> result = service.settle(settle(5_000L, "NGN", false));
    assertSame(row, result.orElseThrow());
    assertEquals(Contribution.Status.FAILED, row.getStatus());
    verify(contributions).save(row);
    assertEquals("failed", capturedAudit().getAction());
    verify(outbox).publishAfterCommit(eq("failed"), any(ContributionAuditEvent.class),
        anyMap(), eq(CORR));
  }

  @Test
  void settleSuccessMarksContributionSettled() {
    Contribution row = persisted(REF);
    stubSettleMatch(row);
    when(gateway.verify(REF, CORR)).thenReturn(new PaystackClient.Verification(true, 5_000L, "NGN"));
    when(audits.save(any(ContributionAuditEvent.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    Optional<Contribution> result = service.settle(settle(5_000L, "ngn", true));
    assertSame(row, result.orElseThrow());
    assertEquals(Contribution.Status.SETTLED, row.getStatus());
    verify(contributions).save(row);
    assertEquals("settled", capturedAudit().getAction());
    verify(outbox).publishAfterCommit(eq("settled"), any(ContributionAuditEvent.class),
        anyMap(), eq(CORR));
    assertEquals(PaymentReconciliation.MatchResult.MATCHED,
        capturedReconciliation().getMatchResult());
  }
  @Test
  void settleAlreadySettledContributionChangesNothing() {
    Contribution row = persisted(REF);
    row.transitionTo(Contribution.Status.SETTLED);
    stubSettleMatch(row);
    when(gateway.verify(REF, CORR)).thenReturn(new PaystackClient.Verification(true, 5_000L, "NGN"));
    Optional<Contribution> result = service.settle(settle(5_000L, "NGN", true));
    assertSame(row, result.orElseThrow());
    verify(contributions, never()).save(any());
    verifyNoInteractions(audits, outbox);
    assertEquals(PaymentReconciliation.MatchResult.MATCHED,
        capturedReconciliation().getMatchResult());
  }
  @Test
  void settleMapsGatewayFaults() {
    stubSettleMatch(contribution(REF));
    ErrorHandler.ValidationFailedException failure =
        new ErrorHandler.ValidationFailedException("gateway");
    when(gateway.verify(REF, CORR)).thenThrow(failure);
    assertSame(failure, assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.settle(settle(5_000L, "NGN", true))));
    doThrow(new IllegalStateException("down")).when(gateway).verify(REF, CORR);
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> service.settle(settle(5_000L, "NGN", true)));
  }
}
