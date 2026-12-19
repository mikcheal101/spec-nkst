package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import contrib.config.ErrorHandler;
import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.domain.ContributionValidator;
import contrib.domain.ContributionValidator.SubmitRequest;
import contrib.domain.ContributionValidator.Violation;
import contrib.repository.ContributionRepository;
import contrib.service.IdempotencyService;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** US1 checkout rules: currency, amount, reference, lifecycle, idempotency. Pure, no I/O. */
class CheckoutRulesTest {

  private static SubmitRequest valid() {
    return new SubmitRequest("NGN", 5_000L, "NGN", 100L, 100_000L, "key-1.0=A", "ref-1.0=A");
  }

  private static SubmitRequest with(SubmitRequest base, String currency, Long amount, String ref) {
    return new SubmitRequest(currency, amount, currency, base.minAmountMinor(),
        base.maxAmountMinor(), base.idempotencyKey(), ref);
  }

  private static Set<String> codes(List<Violation> violations) {
    return violations.stream().map(Violation::code).collect(Collectors.toSet());
  }

  private static Contribution stored() {
    return new Contribution(1L, 2L, 3L, 5_000L, Contribution.Currency.NGN, "key-1", "ref-1");
  }

  private static IdempotencyService.Attempt attempt() {
    return new IdempotencyService.Attempt(2L, 3L, 5_000L, Contribution.Currency.NGN, "ref-1");
  }

  @ParameterizedTest
  @ValueSource(strings = {"USD", "GBP", "EUR", "usd", "gbp"})
  void storedButNonNgnCurrenciesAreRejectedAtRuntime(String currency) {
    SubmitRequest request = with(valid(), currency, 5_000L, "ref-1");
    assertTrue(codes(ContributionValidator.validateSubmit(request))
        .contains("CURRENCY_UNSUPPORTED"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"BTC", "ETH", "USDT", "btc"})
  void cryptoRejected(String currency) {
    SubmitRequest request = with(valid(), currency, 5_000L, "ref-1");
    assertTrue(codes(ContributionValidator.validateSubmit(request)).contains("CRYPTO_REJECTED"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"NGN", "ngn", "Ngn"})
  void ngnAcceptedInAnyCase(String currency) {
    SubmitRequest request = with(valid(), currency, 5_000L, "ref-1");
    assertTrue(ContributionValidator.validateSubmit(request).isEmpty());
  }

  @Test
  void currencyMismatchFlagged() {
    SubmitRequest request = new SubmitRequest("NGN", 5_000L, "USD", 100L, 100_000L, "k-1", "g-1");
    assertTrue(codes(ContributionValidator.validateSubmit(request)).contains("CURRENCY_MISMATCH"));
  }

  @ParameterizedTest
  @ValueSource(longs = {0L, -1L, -5000L})
  void amountMustBePositive(long amount) {
    SubmitRequest request = with(valid(), "NGN", amount, "ref-1");
    assertTrue(codes(ContributionValidator.validateSubmit(request)).contains("AMOUNT_NOT_POSITIVE"));
  }

  @Test
  void amountWithinCategoryBounds() {
    assertTrue(codes(ContributionValidator.validateSubmit(with(valid(), "NGN", 99L, "ref-1")))
        .contains("AMOUNT_BELOW_MIN"));
    assertTrue(codes(ContributionValidator.validateSubmit(with(valid(), "NGN", 100_001L, "ref-1")))
        .contains("AMOUNT_ABOVE_MAX"));
    assertTrue(ContributionValidator.validateSubmit(with(valid(), "NGN", 100L, "ref-1")).isEmpty());
    assertTrue(ContributionValidator.validateSubmit(with(valid(), "NGN", 100_000L, "ref-1")).isEmpty());
  }

  @Test
  void referenceCharsetAccepted() {
    assertTrue(ContributionValidator.validateSubmit(
        with(valid(), "NGN", 5_000L, "PAY-2024.001=STABLE-9.A")).isEmpty());
    assertTrue(ContributionValidator.validateSubmit(with(valid(), "NGN", 5_000L, null)).isEmpty());
  }

  @ParameterizedTest
  @ValueSource(strings = {"pay ref", "ref!", "under_score", "semi;colon", ""})
  void referenceCharsetRejected(String reference) {
    SubmitRequest request = with(valid(), "NGN", 5_000L, reference);
    assertTrue(codes(ContributionValidator.validateSubmit(request))
        .contains("GATEWAY_REFERENCE_INVALID"));
  }

  @Test
  void referenceOver128Rejected() {
    SubmitRequest request = with(valid(), "NGN", 5_000L, "r".repeat(129));
    assertTrue(codes(ContributionValidator.validateSubmit(request))
        .contains("GATEWAY_REFERENCE_INVALID"));
  }

  @Test
  void idempotencyKeyCharsetEnforced() {
    SubmitRequest bad = new SubmitRequest("NGN", 5_000L, "NGN", 100L, 100_000L, "bad key!", "g-1");
    assertTrue(codes(ContributionValidator.validateSubmit(bad)).contains("IDEMPOTENCY_KEY_INVALID"));
    SubmitRequest empty = new SubmitRequest("NGN", 5_000L, "NGN", 100L, 100_000L, "", "g-1");
    assertTrue(codes(ContributionValidator.validateSubmit(empty))
        .contains("IDEMPOTENCY_KEY_REQUIRED"));
  }

  @Test
  void canonicalCustomOtherTypeAccepted() {
    assertEquals("CUSTOM_OTHER", ContributionCategory.CategoryType.CUSTOM_OTHER.name());
    ContributionCategory category = new ContributionCategory(1L, "Harvest",
        ContributionCategory.CategoryType.CUSTOM_OTHER, ContributionCategory.Currency.NGN,
        true, 100L, 100_000L);
    assertTrue(category.isSubmittable());
    assertTrue(category.allowsAmount(5_000L));
  }

  @Test
  void validatorForwardOnlyTransitions() {
    assertTrue(ContributionValidator.canTransition("pending", "settled"));
    assertTrue(ContributionValidator.canTransition("pending", "failed"));
    assertTrue(ContributionValidator.canTransition("settled", "reversed"));
    assertTrue(ContributionValidator.canTransition("PENDING", "SETTLED"));
    assertEquals(false, ContributionValidator.canTransition("pending", "pending"));
    assertEquals(false, ContributionValidator.canTransition("pending", "reversed"));
    assertEquals(false, ContributionValidator.canTransition("settled", "pending"));
    assertEquals(false, ContributionValidator.canTransition("failed", "settled"));
    assertEquals(false, ContributionValidator.canTransition("reversed", "settled"));
    assertEquals(false, ContributionValidator.canTransition("unknown", "settled"));
  }

  @Test
  void entityPendingSettlesOrFails() {
    Contribution settles = stored();
    settles.transitionTo(Contribution.Status.SETTLED);
    assertEquals(Contribution.Status.SETTLED, settles.getStatus());
    Contribution fails = stored();
    fails.transitionTo(Contribution.Status.FAILED);
    assertEquals(Contribution.Status.FAILED, fails.getStatus());
  }

  @Test
  void entitySettledReversesOnly() {
    Contribution contribution = stored();
    contribution.transitionTo(Contribution.Status.SETTLED);
    contribution.transitionTo(Contribution.Status.REVERSED);
    assertEquals(Contribution.Status.REVERSED, contribution.getStatus());
  }

  @Test
  void entityNeverReturnsToPending() {
    Contribution contribution = stored();
    contribution.transitionTo(Contribution.Status.SETTLED);
    assertEquals(false, contribution.canTransitionTo(Contribution.Status.PENDING));
    assertThrows(IllegalStateException.class,
        () -> contribution.transitionTo(Contribution.Status.PENDING));
    Contribution pending = stored();
    assertThrows(IllegalStateException.class,
        () -> pending.transitionTo(Contribution.Status.REVERSED));
    assertThrows(IllegalStateException.class,
        () -> pending.transitionTo(Contribution.Status.PENDING));
  }

  @Test
  void idempotencySamePayloadReturnsOriginal() {
    ContributionRepository repository = mock(ContributionRepository.class);
    when(repository.findByChurchIdAndMemberIdAndIdempotencyKey(1L, 3L, "key-1"))
        .thenReturn(Optional.of(stored()));
    IdempotencyService service = new IdempotencyService(repository);
    Optional<Contribution> replayed = service.replayOrThrow(1L, "key-1", attempt(), "corr-1");
    assertTrue(replayed.isPresent());
    assertEquals("key-1", replayed.get().getIdempotencyKey());
  }

  @Test
  void idempotencyDifferentPayloadConflicts409() {
    ContributionRepository repository = mock(ContributionRepository.class);
    when(repository.findByChurchIdAndMemberIdAndIdempotencyKey(1L, 3L, "key-1"))
        .thenReturn(Optional.of(stored()));
    IdempotencyService service = new IdempotencyService(repository);
    IdempotencyService.Attempt changed = new IdempotencyService.Attempt(2L, 3L, 9_999L,
        Contribution.Currency.NGN, "ref-1");
    assertThrows(ErrorHandler.ReferenceConflictException.class,
        () -> service.replayOrThrow(1L, "key-1", changed, "corr-1"));
  }

  @Test
  void idempotencyScopedPerChurch() {
    ContributionRepository repository = mock(ContributionRepository.class);
    when(repository.findByChurchIdAndMemberIdAndIdempotencyKey(1L, 3L, "key-1"))
        .thenReturn(Optional.of(stored()));
    when(repository.findByChurchIdAndMemberIdAndIdempotencyKey(2L, 3L, "key-1"))
        .thenReturn(Optional.empty());
    IdempotencyService service = new IdempotencyService(repository);
    assertTrue(service.replayOrThrow(2L, "key-1", attempt(), "corr-1").isEmpty());
    assertTrue(service.findExisting(2L, 3L, "key-1").isEmpty());
    assertTrue(service.findExisting(1L, 3L, "key-1").isPresent());
  }

  @Test
  void settledReplayStillMatchesPayload() {
    Contribution settled = stored();
    settled.transitionTo(Contribution.Status.SETTLED);
    ContributionRepository repository = mock(ContributionRepository.class);
    when(repository.findByChurchIdAndMemberIdAndIdempotencyKey(1L, 3L, "key-1"))
        .thenReturn(Optional.of(settled));
    IdempotencyService service = new IdempotencyService(repository);
    assertTrue(service.replayOrThrow(1L, "key-1", attempt(), "corr-1").isPresent());
  }

  @Test
  void currencyRequiredWhenMissingOrBlank() {
    assertTrue(codes(ContributionValidator.validateSubmit(with(valid(), null, 5_000L, "ref-1")))
        .contains("CURRENCY_REQUIRED"));
    assertTrue(codes(ContributionValidator.validateSubmit(with(valid(), "  ", 5_000L, "ref-1")))
        .contains("CURRENCY_REQUIRED"));
  }

  @Test
  void categoryCurrencyOptional() {
    assertTrue(ContributionValidator.validateSubmit(
        new SubmitRequest("NGN", 5_000L, null, 100L, 100_000L, "k-1", "g-1")).isEmpty());
    assertTrue(ContributionValidator.validateSubmit(
        new SubmitRequest("NGN", 5_000L, " ", 100L, 100_000L, "k-1", "g-1")).isEmpty());
    assertTrue(ContributionValidator.validateSubmit(
        new SubmitRequest("ngn", 5_000L, "NGN", 100L, 100_000L, "k-1", "g-1")).isEmpty());
  }

  @Test
  void amountRequiredWhenMissing() {
    assertTrue(codes(ContributionValidator.validateSubmit(with(valid(), "NGN", null, "ref-1")))
        .contains("AMOUNT_REQUIRED"));
  }

  @Test
  void categoryBoundsOptional() {
    assertTrue(ContributionValidator.validateSubmit(
        new SubmitRequest("NGN", 5_000L, "NGN", null, null, "k-1", "g-1")).isEmpty());
  }

  @Test
  void idempotencyKeyRequiredWhenNull() {
    SubmitRequest request = new SubmitRequest("NGN", 5_000L, "NGN", 100L, 100_000L, null, "g-1");
    assertTrue(codes(ContributionValidator.validateSubmit(request))
        .contains("IDEMPOTENCY_KEY_REQUIRED"));
  }

  @Test
  void tokenBoundaryIs128() {
    String ok = "a".repeat(128);
    assertTrue(ContributionValidator.validateSubmit(
        new SubmitRequest("NGN", 5_000L, "NGN", 100L, 100_000L, ok, ok)).isEmpty());
    assertTrue(codes(ContributionValidator.validateSubmit(
        new SubmitRequest("NGN", 5_000L, "NGN", 100L, 100_000L, "a".repeat(129), "g-1")))
        .contains("IDEMPOTENCY_KEY_INVALID"));
  }

  @Test
  void transitionsTrimAndRejectNulls() {
    assertTrue(ContributionValidator.canTransition(" pending ", " SETTLED "));
    assertThrows(NullPointerException.class,
        () -> ContributionValidator.canTransition(null, "settled"));
    assertThrows(NullPointerException.class,
        () -> ContributionValidator.canTransition("pending", null));
  }

  @Test
  void nullRequestRejected() {
    assertThrows(NullPointerException.class, () -> ContributionValidator.validateSubmit(null));
  }

  @Test
  void violationRequiresCodeAndField() {
    assertThrows(NullPointerException.class, () -> new Violation(null, "currency"));
    assertThrows(NullPointerException.class, () -> new Violation("CODE", null));
  }
}
