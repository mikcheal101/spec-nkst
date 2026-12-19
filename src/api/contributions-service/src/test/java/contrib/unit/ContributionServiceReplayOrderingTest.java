package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import contrib.config.ErrorHandler;
import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.gateway.CheckoutGateway;
import contrib.messaging.OutboxRelay;
import contrib.repository.ContributionAuditEventRepository;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import contrib.repository.PaymentReconciliationRepository;
import contrib.service.ContributionService;
import contrib.service.ContributionService.SubmitCommand;
import contrib.service.IdempotencyService;
import contrib.service.VirtualAccountService;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// A stored intent replays by key before the NGN-only policy runs, so legacy
// USD/GBP rows stay retrievable; an absent key never reaches the lookup.
class ContributionServiceReplayOrderingTest {

  private static final long CHURCH = 7L;
  private static final long CATEGORY = 3L;
  private static final long MEMBER = 9L;
  private static final String KEY = "key-1";

  private ContributionCategoryRepository categories;
  private IdempotencyService idempotency;
  private CheckoutGateway gateway;
  private ContributionService service;

  @BeforeEach
  void setUp() {
    categories = mock(ContributionCategoryRepository.class);
    idempotency = mock(IdempotencyService.class);
    gateway = mock(CheckoutGateway.class);
    service = new ContributionService(mock(ContributionRepository.class), categories,
        mock(PaymentReconciliationRepository.class), mock(ContributionAuditEventRepository.class),
        idempotency, mock(OutboxRelay.class), gateway, mock(VirtualAccountService.class));
  }

  @Test
  void storedUsdIntentReplaysBeforeTheNgnOnlyPolicy() {
    Contribution stored = new Contribution(CHURCH, CATEGORY, MEMBER, 5_000L,
        Contribution.Currency.USD, KEY, "ref-1");
    when(idempotency.findExisting(CHURCH, MEMBER, KEY)).thenReturn(Optional.of(stored));
    when(idempotency.replayOrThrow(eq(CHURCH), eq(KEY),
        any(IdempotencyService.Attempt.class), any())).thenReturn(Optional.of(stored));

    ContributionService.SubmitResult result = service.submit(new SubmitCommand(
        CHURCH, CATEGORY, MEMBER, 5_000L, "USD", KEY, null, "member-1", "corr-1"));

    assertTrue(result.replayed());
    assertSame(stored, result.contribution());
    verifyNoInteractions(categories, gateway);
  }

  @Test
  void missingKeySkipsLookupAndStillFailsValidation() {
    when(categories.findByChurchIdAndId(CHURCH, CATEGORY)).thenReturn(Optional.of(
        new ContributionCategory(CHURCH, "Tithe", ContributionCategory.CategoryType.TITHE,
            ContributionCategory.Currency.NGN, true, null, null)));

    ErrorHandler.ValidationFailedException ex = assertThrows(
        ErrorHandler.ValidationFailedException.class, () -> service.submit(new SubmitCommand(
            CHURCH, CATEGORY, MEMBER, 5_000L, "NGN", null, null, "member-1", "corr-1")));

    assertEquals("idempotencyKey", ex.fieldName());
    verify(idempotency, never()).findExisting(any(), any(), any());
  }
}
