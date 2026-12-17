package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import contrib.config.ErrorHandler;
import contrib.domain.Contribution;
import contrib.repository.ContributionRepository;
import contrib.service.IdempotencyService;
import contrib.service.IdempotencyService.Attempt;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** FR-006 idempotency: replay, payload conflict, church scope, and null guards. */
class IdempotencyServiceTest {

  private final ContributionRepository repository = mock(ContributionRepository.class);
  private final IdempotencyService service = new IdempotencyService(repository);

  private static Contribution stored() {
    return new Contribution(1L, 2L, 3L, 5_000L, Contribution.Currency.NGN, "key-1", "ref-1");
  }

  private static Attempt attempt() {
    return new Attempt(2L, 3L, 5_000L, Contribution.Currency.NGN, "ref-1");
  }

  private void storedFor(String key, Contribution stored) {
    when(repository.findByChurchIdAndMemberIdAndIdempotencyKey(1L, 3L, key)).thenReturn(Optional.of(stored));
  }

  @Test
  void samePayloadReplaysOriginal() {
    storedFor("key-1", stored());
    assertEquals("key-1", service.replayOrThrow(1L, "key-1", attempt(), "corr-1")
        .orElseThrow().getIdempotencyKey());
  }

  @Test
  void missingKeyReturnsEmpty() {
    when(repository.findByChurchIdAndMemberIdAndIdempotencyKey(1L, 3L, "absent")).thenReturn(Optional.empty());
    assertTrue(service.replayOrThrow(1L, "absent", attempt(), "corr-1").isEmpty());
  }

  @Test
  void categoryMismatchConflicts() {
    storedFor("key-1", stored());
    Attempt changed = new Attempt(9L, 3L, 5_000L, Contribution.Currency.NGN, "ref-1");
    assertThrows(ErrorHandler.ReferenceConflictException.class,
        () -> service.replayOrThrow(1L, "key-1", changed, "corr-1"));
  }

  @Test
  void memberMismatchIsIsolatedNotConflicted() {
    storedFor("key-1", stored());
    Attempt otherMember = new Attempt(2L, 9L, 5_000L, Contribution.Currency.NGN, "ref-1");
    assertTrue(service.replayOrThrow(1L, "key-1", otherMember, "corr-1").isEmpty(),
        "D8 scopes the key per member, so another member never sees it");
  }

  @Test
  void amountMismatchConflicts() {
    storedFor("key-1", stored());
    Attempt changed = new Attempt(2L, 3L, 9_999L, Contribution.Currency.NGN, "ref-1");
    assertThrows(ErrorHandler.ReferenceConflictException.class,
        () -> service.replayOrThrow(1L, "key-1", changed, "corr-1"));
  }

  @Test
  void currencyMismatchConflicts() {
    storedFor("key-1", stored());
    Attempt changed = new Attempt(2L, 3L, 5_000L, Contribution.Currency.USD, "ref-1");
    assertThrows(ErrorHandler.ReferenceConflictException.class,
        () -> service.replayOrThrow(1L, "key-1", changed, "corr-1"));
  }

  @Test
  void gatewayReferenceIsExcludedFromTheFingerprint() {
    storedFor("key-1", stored());
    Attempt changed = new Attempt(2L, 3L, 5_000L, Contribution.Currency.NGN, "ref-2");
    assertTrue(service.replayOrThrow(1L, "key-1", changed, "corr-1").isPresent());
  }

  @Test
  void differentReferenceStillReplaysTheSamePayload() {
    storedFor("key-1",
        new Contribution(1L, 2L, 3L, 5_000L, Contribution.Currency.NGN, "key-1", "ref-1"));
    Attempt attempt = new Attempt(2L, 3L, 5_000L, Contribution.Currency.NGN, "ref-other");
    assertTrue(service.replayOrThrow(1L, "key-1", attempt, "corr-1").isPresent());
  }

  @Test
  void nullGatewayReferenceMatchesNull() {
    storedFor("key-1",
        new Contribution(1L, 2L, 3L, 5_000L, Contribution.Currency.NGN, "key-1", null));
    Attempt attempt = new Attempt(2L, 3L, 5_000L, Contribution.Currency.NGN, null);
    assertTrue(service.replayOrThrow(1L, "key-1", attempt, "corr-1").isPresent());
  }

  @Test
  void findExistingForwardsChurchScope() {
    storedFor("key-1", stored());
    assertTrue(service.findExisting(1L, 3L, "key-1").isPresent());
    verify(repository).findByChurchIdAndMemberIdAndIdempotencyKey(1L, 3L, "key-1");
  }

  @Test
  void unsafeCorrelationStillReplays() {
    storedFor("key-1", stored());
    assertTrue(service.replayOrThrow(1L, "key-1", attempt(), "bad corr!").isPresent());
  }

  @Test
  void nullGuards() {
    assertThrows(NullPointerException.class, () -> new IdempotencyService(null));
    assertThrows(NullPointerException.class, () -> service.findExisting(null, 3L, "k"));
    assertThrows(NullPointerException.class, () -> service.findExisting(1L, 3L, null));
    assertThrows(NullPointerException.class,
        () -> service.replayOrThrow(null, "k", attempt(), "c"));
    assertThrows(NullPointerException.class,
        () -> service.replayOrThrow(1L, null, attempt(), "c"));
    assertThrows(NullPointerException.class,
        () -> service.replayOrThrow(1L, "k", null, "c"));
    assertThrows(NullPointerException.class,
        () -> new Attempt(null, 3L, 5_000L, Contribution.Currency.NGN, "r"));
    assertThrows(NullPointerException.class,
        () -> new Attempt(2L, null, 5_000L, Contribution.Currency.NGN, "r"));
    assertThrows(NullPointerException.class,
        () -> new Attempt(2L, 3L, null, Contribution.Currency.NGN, "r"));
    assertThrows(NullPointerException.class,
        () -> new Attempt(2L, 3L, 5_000L, null, "r"));
  }
}
