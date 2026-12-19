package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import contrib.domain.ContributionCategory;
import contrib.domain.ContributionCategory.CategoryType;
import contrib.domain.ContributionCategory.Currency;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.time.Instant;
import org.junit.jupiter.api.Test;

// Pure unit checks for category validation, bounds, and lifecycle defaults.
class ContributionCategoryTest {

  private static ContributionCategory category(Boolean active, Long min, Long max) {
    return new ContributionCategory(1L, "Harvest", CategoryType.CUSTOM_OTHER,
        Currency.NGN, active, min, max);
  }

  private static ContributionCategory bare() throws Exception {
    Constructor<ContributionCategory> constructor =
        ContributionCategory.class.getDeclaredConstructor();
    constructor.setAccessible(true);
    return constructor.newInstance();
  }

  private static void invoke(Object target, String name) throws Exception {
    Method method = target.getClass().getDeclaredMethod(name);
    method.setAccessible(true);
    method.invoke(target);
  }

  @Test
  void constructorStoresEveryField() {
    ContributionCategory saved = category(true, 100L, 100_000L);

    assertEquals(1L, saved.getChurchId());
    assertEquals("Harvest", saved.getName());
    assertEquals(CategoryType.CUSTOM_OTHER, saved.getType());
    assertEquals(Currency.NGN, saved.getCurrency());
    assertTrue(saved.isActive());
    assertTrue(saved.isSubmittable());
    assertEquals(100L, saved.getMinAmountMinor());
    assertEquals(100_000L, saved.getMaxAmountMinor());
    assertNull(saved.getId());
    assertNotNull(saved.getCreatedAt());
    assertNotNull(saved.getUpdatedAt());
    assertEquals(3, CategoryType.values().length);
    assertEquals(3, Currency.values().length);
  }

  @Test
  void constructorRejectsMissingRequiredFields() {
    assertThrows(NullPointerException.class,
        () -> new ContributionCategory(null, "n", CategoryType.TITHE, Currency.NGN,
            true, null, null));
    assertThrows(NullPointerException.class,
        () -> new ContributionCategory(1L, null, CategoryType.TITHE, Currency.NGN,
            true, null, null));
    assertThrows(NullPointerException.class,
        () -> new ContributionCategory(1L, "n", null, Currency.NGN, true, null, null));
    assertThrows(NullPointerException.class,
        () -> new ContributionCategory(1L, "n", CategoryType.TITHE, null, true, null, null));
  }

  @Test
  void nameHoldsOneToHundredCharacters() {
    assertEquals(1, new ContributionCategory(1L, "a", CategoryType.TITHE, Currency.NGN,
        true, null, null).getName().length());
    assertEquals(100, new ContributionCategory(1L, "x".repeat(100), CategoryType.TITHE,
        Currency.NGN, true, null, null).getName().length());
    assertThrows(IllegalArgumentException.class,
        () -> new ContributionCategory(1L, "", CategoryType.TITHE, Currency.NGN,
            true, null, null));
    assertThrows(IllegalArgumentException.class,
        () -> new ContributionCategory(1L, "x".repeat(101), CategoryType.TITHE,
            Currency.NGN, true, null, null));
  }

  @Test
  void boundsStayNonNegativeAndOrdered() {
    assertThrows(IllegalArgumentException.class, () -> category(true, -1L, null));
    assertThrows(IllegalArgumentException.class, () -> category(true, null, -1L));
    assertThrows(IllegalArgumentException.class, () -> category(true, 200L, 100L));
    assertEquals(100L, category(true, 100L, 100L).getMaxAmountMinor());
  }

  @Test
  void activeDefaultsFalseAndControlsSubmittable() {
    ContributionCategory unset = category(null, null, null);

    assertFalse(unset.isActive());
    assertFalse(unset.isSubmittable());
    assertTrue(category(true, null, null).isSubmittable());
    assertFalse(category(false, null, null).isSubmittable());
  }

  @Test
  void submittableRequiresAcceptedCurrency() throws Exception {
    ContributionCategory bare = bare();
    var active = ContributionCategory.class.getDeclaredField("active");
    active.setAccessible(true);
    active.setBoolean(bare, true);

    assertFalse(bare.isSubmittable(), "a row without currency is never submittable");
    assertFalse(new ContributionCategory(1L, "Mission", CategoryType.OFFERING,
        Currency.USD, true, null, null).isSubmittable());
  }

  @Test
  void allowsAmountHonoursOptionalBounds() {
    ContributionCategory open = category(true, null, null);
    assertTrue(open.allowsAmount(0));
    assertTrue(open.allowsAmount(Long.MAX_VALUE));
    ContributionCategory minOnly = category(true, 100L, null);
    assertFalse(minOnly.allowsAmount(99));
    assertTrue(minOnly.allowsAmount(100));
    ContributionCategory maxOnly = category(true, null, 100L);
    assertTrue(maxOnly.allowsAmount(100));
    assertFalse(maxOnly.allowsAmount(101));
    ContributionCategory both = category(true, 100L, 200L);
    assertTrue(both.allowsAmount(150));
    assertFalse(both.allowsAmount(99));
    assertFalse(both.allowsAmount(201));
  }

  @Test
  void onCreateFillsMissingTimestampsOnly() throws Exception {
    ContributionCategory bare = bare();
    assertNull(bare.getCreatedAt());
    invoke(bare, "onCreate");
    assertNotNull(bare.getCreatedAt());
    assertNotNull(bare.getUpdatedAt());

    ContributionCategory built = category(true, null, null);
    Instant created = built.getCreatedAt();
    Instant updated = built.getUpdatedAt();
    invoke(built, "onCreate");
    assertSame(created, built.getCreatedAt());
    assertSame(updated, built.getUpdatedAt());
  }

  @Test
  void onUpdateRefreshesUpdatedAt() throws Exception {
    ContributionCategory saved = category(true, null, null);
    Instant before = saved.getUpdatedAt();

    invoke(saved, "onUpdate");

    assertFalse(saved.getUpdatedAt().isBefore(before));
  }
}
