package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import contrib.domain.Contribution;
import contrib.repository.ContributionRepository;
import contrib.service.IdempotencyService;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * T056 retention: a pending key never retires by age, and a final-state key
 * retires only after its final state plus 24 hours for late webhooks (D8).
 */
class IdempotencyRetentionTest {

  private final IdempotencyService service =
      new IdempotencyService(mock(ContributionRepository.class));

  private static Contribution gift() {
    return new Contribution(1L, 2L, 3L, 5_000L, Contribution.Currency.NGN, "key-1", "ref-1");
  }

  @Test
  void pendingIsNeverRetirableByAge() {
    Contribution pending = gift();
    Instant changed = pending.getUpdatedAt();

    assertTrue(service.retirableAt(pending).isEmpty());
    assertFalse(service.mayRetire(pending, changed.plus(Duration.ofDays(30))));
  }

  @Test
  void settledRetiresOnlyAfterFinalStatePlusTwentyFourHours() {
    Contribution settled = gift();
    settled.transitionTo(Contribution.Status.SETTLED);
    Instant changed = settled.getUpdatedAt();

    assertEquals(changed.plus(Duration.ofHours(24)),
        service.retirableAt(settled).orElseThrow());
    assertFalse(service.mayRetire(settled, changed.plus(Duration.ofHours(23))));
    assertTrue(service.mayRetire(settled, changed.plus(Duration.ofHours(24))));
  }

  @Test
  void failedRetiresAfterTheSameWindow() {
    Contribution failed = gift();
    failed.transitionTo(Contribution.Status.FAILED);

    assertTrue(service.mayRetire(failed,
        failed.getUpdatedAt().plus(Duration.ofHours(25))));
  }

  @Test
  void nullGuards() {
    assertThrows(NullPointerException.class, () -> service.retirableAt(null));
    assertThrows(NullPointerException.class, () -> service.mayRetire(gift(), null));
  }
}
