package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import contrib.config.ErrorHandler;
import contrib.domain.ContributionAuditEvent;
import contrib.domain.ContributionCategory;
import contrib.security.CategoryGuard;
import contrib.security.CategoryGuard.Caller;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * US2 category role guard (TDD red phase). Pure unit test, no I/O.
 *
 * <p>Covers FR-004 and data-model section 1: only church-admins of their own
 * church and super-admins govern categories; every other caller receives 403;
 * no new roles exist; deactivation stops submits through
 * {@code ContributionCategory.isSubmittable} while past records stay intact.
 *
 * <p>The {@code contrib.security.CategoryGuard} type lands in T033/T034, so
 * this file FAILS now and passes once it lands. Expected API, kept minimal on
 * purpose: {@code Caller} is a {@code (subject, churchId, roles)} record using
 * the existing role names {@code church-admin}, {@code super-admin} and
 * {@code member}; {@code requireCategoryAdmin} throws
 * {@code ErrorHandler.ForbiddenException} (already mapped to HTTP 403) on
 * denial; {@code canSubmit} delegates to the live entity state and returns
 * false for null.
 */
class CategoryGuardTest {

  private static Caller admin(String church) {
    return new Caller("admin-1", church, Set.of("church-admin"));
  }

  private static Caller superAdmin(String church) {
    return new Caller("root-1", church, Set.of("super-admin"));
  }

  private static Caller member(String church) {
    return new Caller("member-1", church, Set.of("member"));
  }

  private static void denied(Caller caller, String categoryChurch) {
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> CategoryGuard.requireCategoryAdmin(caller, categoryChurch));
  }

  @Test
  void churchAdminOwnChurch_allowed() {
    CategoryGuard.requireCategoryAdmin(admin("ch_001"), "ch_001");
  }

  @Test
  void churchAdminOtherChurch_denied() {
    denied(admin("ch_001"), "ch_002");
  }

  @Test
  void churchAdminWithoutChurch_denied() {
    denied(admin(null), "ch_001");
    denied(new Caller("admin-1", "  ", Set.of("church-admin")), "ch_001");
  }

  @Test
  void blankSubject_deniedEvenWithPowerfulRole() {
    denied(new Caller(" ", "ch_001", Set.of("super-admin")), "ch_001");
    denied(new Caller(null, "ch_001", Set.of("church-admin")), "ch_001");
  }

  @Test
  void nullRoles_deniedFailClosed() {
    denied(new Caller("admin-1", "ch_001", null), "ch_001");
  }

  @Test
  void blankCategoryChurch_denied() {
    denied(admin("ch_001"), null);
    denied(admin("ch_001"), "   ");
  }

  @Test
  void churchAdminMatchingTrimmedScope_allowed() {
    CategoryGuard.requireCategoryAdmin(admin(" ch_001 "), "ch_001");
    CategoryGuard.requireCategoryAdmin(admin("ch_001"), " ch_001 ");
  }

  @Test
  void superAdminAnyChurch_allowed() {
    CategoryGuard.requireCategoryAdmin(superAdmin("ch_001"), "ch_001");
    CategoryGuard.requireCategoryAdmin(superAdmin("ch_001"), "ch_002");
    CategoryGuard.requireCategoryAdmin(superAdmin(null), "ch_002");
  }

  @Test
  void memberOwnChurch_denied403() {
    denied(member("ch_001"), "ch_001");
  }

  @Test
  void unknownRoles_deniedNoNewRoles() {
    denied(new Caller("auditor-1", "ch_001", Set.of("auditor")), "ch_001");
    denied(new Caller("finance-1", "ch_001", Set.of("finance-manager")), "ch_001");
    denied(new Caller("nobody-1", "ch_001", Set.of()), "ch_001");
    denied(new Caller("both-1", "ch_001", Set.of("member", "auditor")), "ch_001");
  }

  @Test
  void nullCaller_denied() {
    denied(null, "ch_001");
  }

  @Test
  void guardConsultsLiveEntityState() {
    ContributionCategory open = mock(ContributionCategory.class);
    when(open.isSubmittable()).thenReturn(true);
    assertTrue(CategoryGuard.canSubmit(open));
    ContributionCategory retired = mock(ContributionCategory.class);
    when(retired.isSubmittable()).thenReturn(false);
    assertFalse(CategoryGuard.canSubmit(retired));
    assertFalse(CategoryGuard.canSubmit(null));
  }

  @Test
  void deactivationStopsSubmitsButKeepsHistory() {
    ContributionCategory live = new ContributionCategory(1L, "Harvest Giving",
        ContributionCategory.CategoryType.CUSTOM_OTHER, ContributionCategory.Currency.NGN,
        true, 100L, 100_000L);
    assertTrue(CategoryGuard.canSubmit(live));
    ContributionCategory retired = new ContributionCategory(1L, "Harvest Giving",
        ContributionCategory.CategoryType.CUSTOM_OTHER, ContributionCategory.Currency.NGN,
        false, 100L, 100_000L);
    assertFalse(CategoryGuard.canSubmit(retired));
    assertEquals("Harvest Giving", retired.getName());
    assertEquals(ContributionCategory.CategoryType.CUSTOM_OTHER, retired.getType());
    assertEquals(ContributionCategory.Currency.NGN, retired.getCurrency());
    assertEquals(100L, retired.getMinAmountMinor());
    assertEquals(100_000L, retired.getMaxAmountMinor());
    assertTrue(retired.allowsAmount(5_000L));
  }

  @Test
  void categoryAuditShape_carriesActorActionReasonWithoutSecrets() {
    ContributionAuditEvent event = new ContributionAuditEvent(1L, "admin-1",
        "CATEGORY_DEACTIVATED", ContributionAuditEvent.EntityType.CATEGORY, 7L,
        "COLLECTION_CLOSED", Instant.parse("2026-12-10T10:00:00Z"));
    assertEquals(ContributionAuditEvent.EntityType.CATEGORY, event.getEntityType());
    assertEquals(1L, event.getChurchId());
    assertEquals("admin-1", event.getActorId());
    assertFalse(event.getAction().isBlank());
    assertFalse(event.getReasonCode().isBlank());
    assertTrue(event.getOccurredAt() != null);
    for (var method : event.getClass().getMethods()) {
      String name = method.getName().toLowerCase();
      assertFalse(name.contains("secret") || name.contains("password")
          || name.contains("apikey") || name.contains("signature")
          || name.contains("credential") || name.contains("privatekey"),
          "audit exposes secret accessor " + method.getName());
    }
  }
}
