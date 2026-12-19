package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
import contrib.service.BankTransferService;
import contrib.service.BankTransferService.BankTransferCommand;
import contrib.service.BankTransferService.BankTransferResult;
import contrib.service.IdempotencyService;
import contrib.service.VirtualAccountService;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

// Bank-transfer initiate rules (US4, FR-008). Mockito only, no Spring context.
class BankTransferServiceTest {

  private ContributionRepository contributions;

  private ContributionCategoryRepository categories;

  private ContributionAuditEventRepository audits;

  private IdempotencyService idempotency;

  private OutboxRelay outbox;

  private VirtualAccountService accounts;

  private BankTransferService service;

  private ContributionAuditEvent audit;

  @BeforeEach
  void setUp() {
    contributions = mock(ContributionRepository.class);
    categories = mock(ContributionCategoryRepository.class);
    audits = mock(ContributionAuditEventRepository.class);
    idempotency = mock(IdempotencyService.class);
    outbox = mock(OutboxRelay.class);
    accounts = mock(VirtualAccountService.class);
    service = new BankTransferService(contributions, categories, audits,
        idempotency, outbox, accounts);
    audit = mock(ContributionAuditEvent.class);
    when(audits.save(any())).thenReturn(audit);
  }

  @Test
  void submit_persistsPendingAndIssuesAccount() {
    stubNewSubmission();

    BankTransferResult result = service.submitBankTransfer(command("member-1"));

    assertFalse(result.replayed());
    assertEquals(account(), result.account());
    verify(contributions).save(any(Contribution.class));
    ArgumentCaptor<ContributionAuditEvent> captured =
        ArgumentCaptor.forClass(ContributionAuditEvent.class);
    verify(audits).save(captured.capture());
    ContributionAuditEvent event = captured.getValue();
    assertEquals("member-1", event.getActorId());
    assertEquals("pending", event.getAction());
    assertEquals(ContributionAuditEvent.EntityType.CONTRIBUTION, event.getEntityType());
    assertEquals(11L, event.getEntityId());
    assertEquals("SUBMITTED", event.getReasonCode());
    verify(outbox).publishAfterCommit(eq("pending"), same(audit), any(), eq("corr-1"));
  }

  @Test
  void submit_blankActorRecordsSystem() {
    stubNewSubmission();

    service.submitBankTransfer(command(" "));

    assertEquals("system", capturedAudit().getActorId());
  }

  @Test
  void submit_nullActorRecordsSystem() {
    stubNewSubmission();

    service.submitBankTransfer(command(null));

    assertEquals("system", capturedAudit().getActorId());
  }

  @Test
  void submit_unknownCategoryIsForbidden() {
    when(categories.findByChurchIdAndId(7L, 3L)).thenReturn(Optional.empty());

    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> service.submitBankTransfer(command("member-1")));
    verify(contributions, never()).save(any());
  }

  @Test
  void submit_inactiveCategoryIsUnprocessable() {
    when(categories.findByChurchIdAndId(7L, 3L))
        .thenReturn(Optional.of(category(false)));

    ResponseStatusException ex = assertThrows(ResponseStatusException.class,
        () -> service.submitBankTransfer(command("member-1")));

    assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatusCode());
    assertEquals("CATEGORY_INACTIVE", ex.getReason());
  }

  @Test
  void submit_currencyMismatchIsUnprocessable() {
    when(categories.findByChurchIdAndId(7L, 3L))
        .thenReturn(Optional.of(category(true)));

    ResponseStatusException ex = assertThrows(ResponseStatusException.class,
        () -> service.submitBankTransfer(
            new BankTransferCommand(7L, 3L, 9L, 5000L, "USD", "key-001",
                "member-1", "corr-1")));

    assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatusCode());
    assertEquals("CURRENCY_MISMATCH", ex.getReason());
  }

  @Test
  void submit_otherViolationIsValidationFailure() {
    when(categories.findByChurchIdAndId(7L, 3L))
        .thenReturn(Optional.of(category(true)));

    ErrorHandler.ValidationFailedException ex =
        assertThrows(ErrorHandler.ValidationFailedException.class,
            () -> service.submitBankTransfer(
                new BankTransferCommand(7L, 3L, 9L, 0L, "NGN", "key-001",
                    "member-1", "corr-1")));

    assertEquals("amountMinor", ex.fieldName());
    verify(contributions, never()).save(any());
  }

  @Test
  void submit_replayReturnsOriginalWithoutNewWrites() {
    Contribution original = new Contribution(7L, 3L, 9L, 5000L,
        Contribution.Currency.NGN, "key-001", "ref-001");
    when(categories.findByChurchIdAndId(7L, 3L))
        .thenReturn(Optional.of(category(true)));
    when(idempotency.findExisting(7L, 9L, "key-001")).thenReturn(Optional.of(original));
    when(idempotency.replayOrThrow(eq(7L), eq("key-001"), any(), eq("corr-1")))
        .thenReturn(Optional.of(original));
    when(accounts.replay(any(), any(), anyLong(), anyString(), anyString()))
        .thenReturn(account());

    BankTransferResult result = service.submitBankTransfer(command("member-1"));

    assertTrue(result.replayed());
    assertSame(original, result.contribution());
    assertEquals(account(), result.account());
    verify(contributions, never()).save(any());
    verify(outbox, never()).publishAfterCommit(any(), any(), any(), any());
  }

  @Test
  void submit_replayOfFinalContributionReleasesAccountAndConflicts() {
    Contribution settled = new Contribution(7L, 3L, 9L, 5000L,
        Contribution.Currency.NGN, "key-001", "ref-001");
    settled.transitionTo(Contribution.Status.SETTLED);
    when(categories.findByChurchIdAndId(7L, 3L))
        .thenReturn(Optional.of(category(true)));
    when(idempotency.findExisting(7L, 9L, "key-001")).thenReturn(Optional.of(settled));
    when(idempotency.replayOrThrow(eq(7L), eq("key-001"), any(), eq("corr-1")))
        .thenReturn(Optional.of(settled));

    ResponseStatusException ex = assertThrows(ResponseStatusException.class,
        () -> service.submitBankTransfer(command("member-1")));

    assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
    assertEquals("CONTRIBUTION_FINAL", ex.getReason());
    verify(accounts).release("ref-001");
    verify(accounts, never()).replay(anyLong(), anyLong(), anyLong(), anyString(), anyString());
  }

  @Test
  void submit_replayConflictThrows() {
    Contribution original = new Contribution(7L, 3L, 9L, 5000L,
        Contribution.Currency.NGN, "key-001", "ref-001");
    when(categories.findByChurchIdAndId(7L, 3L))
        .thenReturn(Optional.of(category(true)));
    when(idempotency.findExisting(7L, 9L, "key-001")).thenReturn(Optional.of(original));
    when(idempotency.replayOrThrow(eq(7L), eq("key-001"), any(), eq("corr-1")))
        .thenReturn(Optional.empty());

    assertThrows(ErrorHandler.ReferenceConflictException.class,
        () -> service.submitBankTransfer(command("member-1")));
    verify(contributions, never()).save(any());
  }

  @Test
  void submit_gatewayRejectsIssuanceAsValidationFailure() {
    when(categories.findByChurchIdAndId(7L, 3L))
        .thenReturn(Optional.of(category(true)));
    when(idempotency.findExisting(7L, 9L, "key-001")).thenReturn(Optional.empty());
    Contribution saved = savedContribution();
    when(contributions.save(any())).thenReturn(saved);
    when(accounts.issue(anyLong(), anyLong(), anyLong(), anyString(), anyString()))
        .thenThrow(new IllegalArgumentException("currency"));

    ErrorHandler.ValidationFailedException ex =
        assertThrows(ErrorHandler.ValidationFailedException.class,
            () -> service.submitBankTransfer(command("member-1")));

    assertEquals("currency", ex.fieldName());
    verify(outbox, never()).publishAfterCommit(any(), any(), any(), any());
  }

  @Test
  void submit_nullCommandThrows() {
    assertThrows(NullPointerException.class, () -> service.submitBankTransfer(null));
  }

  private void stubNewSubmission() {
    when(categories.findByChurchIdAndId(7L, 3L))
        .thenReturn(Optional.of(category(true)));
    when(idempotency.findExisting(7L, 9L, "key-001")).thenReturn(Optional.empty());
    Contribution saved = savedContribution();
    when(contributions.save(any())).thenReturn(saved);
    when(accounts.issue(anyLong(), anyLong(), anyLong(), anyString(), anyString()))
        .thenReturn(account());
  }

  private ContributionAuditEvent capturedAudit() {
    ArgumentCaptor<ContributionAuditEvent> captured =
        ArgumentCaptor.forClass(ContributionAuditEvent.class);
    verify(audits).save(captured.capture());
    return captured.getValue();
  }

  private BankTransferCommand command(String actor) {
    return new BankTransferCommand(7L, 3L, 9L, 5000L, "NGN", "key-001",
        actor, "corr-1");
  }

  private ContributionCategory category(boolean active) {
    return new ContributionCategory(7L, "Tithe",
        ContributionCategory.CategoryType.TITHE, ContributionCategory.Currency.NGN,
        active, null, null);
  }

  private Contribution savedContribution() {
    Contribution saved = mock(Contribution.class);
    when(saved.getId()).thenReturn(11L);
    when(saved.getChurchId()).thenReturn(7L);
    when(saved.getCategoryId()).thenReturn(3L);
    when(saved.getMemberId()).thenReturn(9L);
    when(saved.getAmountMinor()).thenReturn(5000L);
    when(saved.getCurrency()).thenReturn(Contribution.Currency.NGN);
    when(saved.getGatewayReference()).thenReturn("c-ref");
    return saved;
  }

  private VirtualAccountService.VirtualAccount account() {
    return new VirtualAccountService.VirtualAccount("0123456789", "Example Bank",
        5000L, "NGN", "c-ref", 11L);
  }
}
