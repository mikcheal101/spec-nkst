package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import contrib.domain.Contribution;
import contrib.domain.Contribution.Currency;
import contrib.domain.Contribution.Status;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.time.Instant;
import org.junit.jupiter.api.Test;

// Pure unit checks for contribution validation and the forward-only lifecycle.
class ContributionTest {

  private static Contribution gift() {
    return new Contribution(1L, 2L, 3L, 5000L, Currency.NGN, "key-1", "ref-1");
  }

  private static Contribution bare() throws Exception {
    Constructor<Contribution> constructor = Contribution.class.getDeclaredConstructor();
    constructor.setAccessible(true);
    return constructor.newInstance();
  }

  private static void invoke(Object target, String name) throws Exception {
    Method method = target.getClass().getDeclaredMethod(name);
    method.setAccessible(true);
    method.invoke(target);
  }

  @Test
  void constructorStoresEveryFieldAndStartsPending() {
    Contribution saved = gift();

    assertEquals(1L, saved.getChurchId());
    assertEquals(2L, saved.getCategoryId());
    assertEquals(3L, saved.getMemberId());
    assertEquals(5000L, saved.getAmountMinor());
    assertEquals(Currency.NGN, saved.getCurrency());
    assertEquals("key-1", saved.getIdempotencyKey());
    assertEquals("ref-1", saved.getGatewayReference());
    assertEquals(Status.PENDING, saved.getStatus());
    assertNull(saved.getId());
    assertNotNull(saved.getCreatedAt());
    assertNotNull(saved.getUpdatedAt());
    assertEquals(2, Currency.values().length);
    assertEquals(4, Status.values().length);
  }

  @Test
  void constructorRejectsMissingRequiredFields() {
    assertThrows(NullPointerException.class,
        () -> new Contribution(null, 2L, 3L, 5000L, Currency.NGN, "key-1", "ref-1"));
    assertThrows(NullPointerException.class,
        () -> new Contribution(1L, null, 3L, 5000L, Currency.NGN, "key-1", "ref-1"));
    assertThrows(NullPointerException.class,
        () -> new Contribution(1L, 2L, null, 5000L, Currency.NGN, "key-1", "ref-1"));
    assertThrows(NullPointerException.class,
        () -> new Contribution(1L, 2L, 3L, 5000L, null, "key-1", "ref-1"));
    assertThrows(NullPointerException.class,
        () -> new Contribution(1L, 2L, 3L, 5000L, Currency.NGN, null, "ref-1"));
  }

  @Test
  void amountMustBePositive() {
    assertThrows(IllegalArgumentException.class,
        () -> new Contribution(1L, 2L, 3L, 0L, Currency.NGN, "key-1", "ref-1"));
    assertThrows(IllegalArgumentException.class,
        () -> new Contribution(1L, 2L, 3L, -1L, Currency.NGN, "key-1", "ref-1"));
    assertEquals(1L, new Contribution(1L, 2L, 3L, 1L, Currency.USD, "k", "r")
        .getAmountMinor());
  }

  @Test
  void idempotencyKeyHoldsOneToHundredTwentyEightCharacters() {
    assertEquals(128, new Contribution(1L, 2L, 3L, 5000L, Currency.NGN,
        "k".repeat(128), "ref-1").getIdempotencyKey().length());
    assertThrows(IllegalArgumentException.class,
        () -> new Contribution(1L, 2L, 3L, 5000L, Currency.NGN, "", "ref-1"));
    assertThrows(IllegalArgumentException.class,
        () -> new Contribution(1L, 2L, 3L, 5000L, Currency.NGN, "k".repeat(129), "ref-1"));
  }

  @Test
  void transitionMatrixIsForwardOnly() {
    Contribution pending = gift();
    assertTrue(pending.canTransitionTo(Status.SETTLED));
    assertTrue(pending.canTransitionTo(Status.FAILED));
    assertFalse(pending.canTransitionTo(Status.PENDING));
    assertFalse(pending.canTransitionTo(Status.REVERSED));

    Contribution settled = gift();
    settled.transitionTo(Status.SETTLED);
    assertTrue(settled.canTransitionTo(Status.REVERSED));
    assertFalse(settled.canTransitionTo(Status.SETTLED));
    assertFalse(settled.canTransitionTo(Status.PENDING));
    assertFalse(settled.canTransitionTo(Status.FAILED));

    Contribution failed = gift();
    failed.transitionTo(Status.FAILED);
    assertFalse(failed.canTransitionTo(Status.SETTLED));
    assertFalse(failed.canTransitionTo(Status.REVERSED));

    Contribution reversed = gift();
    reversed.transitionTo(Status.SETTLED);
    reversed.transitionTo(Status.REVERSED);
    assertFalse(reversed.canTransitionTo(Status.SETTLED));
    assertFalse(reversed.canTransitionTo(Status.REVERSED));
  }

  @Test
  void transitionUpdatesStatusAndTimestamp() {
    Contribution saved = gift();
    Instant before = saved.getUpdatedAt();

    saved.transitionTo(Status.SETTLED);

    assertEquals(Status.SETTLED, saved.getStatus());
    assertFalse(saved.getUpdatedAt().isBefore(before));
  }

  @Test
  void illegalTransitionsThrow() {
    Contribution pending = gift();
    assertThrows(IllegalStateException.class, () -> pending.transitionTo(Status.REVERSED));

    Contribution settled = gift();
    settled.transitionTo(Status.SETTLED);
    assertThrows(IllegalStateException.class, () -> settled.transitionTo(Status.PENDING));

    Contribution failed = gift();
    failed.transitionTo(Status.FAILED);
    assertThrows(IllegalStateException.class, () -> failed.transitionTo(Status.SETTLED));

    Contribution reversed = gift();
    reversed.transitionTo(Status.SETTLED);
    reversed.transitionTo(Status.REVERSED);
    assertThrows(IllegalStateException.class, () -> reversed.transitionTo(Status.SETTLED));
  }

  @Test
  void nullTargetStatusRejected() {
    assertThrows(NullPointerException.class, () -> gift().canTransitionTo(null));
    assertThrows(NullPointerException.class, () -> gift().transitionTo(null));
  }

  @Test
  void onCreateFillsDefaultsOnly() throws Exception {
    Contribution bare = bare();
    assertNull(bare.getStatus());
    invoke(bare, "onCreate");
    assertNotNull(bare.getCreatedAt());
    assertNotNull(bare.getUpdatedAt());
    assertEquals(Status.PENDING, bare.getStatus());

    Contribution built = gift();
    Instant created = built.getCreatedAt();
    Instant updated = built.getUpdatedAt();
    invoke(built, "onCreate");
    assertSame(created, built.getCreatedAt());
    assertSame(updated, built.getUpdatedAt());
    assertEquals(Status.PENDING, built.getStatus());
  }

  @Test
  void onUpdateRefreshesUpdatedAt() throws Exception {
    Contribution saved = gift();
    Instant before = saved.getUpdatedAt();

    invoke(saved, "onUpdate");

    assertFalse(saved.getUpdatedAt().isBefore(before));
  }
}
