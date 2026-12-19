package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import contrib.config.CurrencyUnsupportedException;
import contrib.config.ErrorHandler;
import contrib.domain.ContributionAuditEvent;
import contrib.domain.ContributionCategory;
import contrib.repository.ContributionAuditEventRepository;
import contrib.repository.ContributionCategoryRepository;
import contrib.security.ScopeResolver;
import contrib.security.SuperAdminGrantStore;
import contrib.service.CategoryService;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

// Edge paths for category governance: validation, denial, listing, and the
// post-commit outbox hook. Update audits live in CategoryUpdateAuditTest.
class CategoryServiceEdgeTest {

  private ContributionCategoryRepository categories;
  private ContributionAuditEventRepository audits;
  private SuperAdminGrantStore grants;
  private CategoryService service;

  @BeforeEach
  void setUp() {
    categories = mock(ContributionCategoryRepository.class);
    audits = mock(ContributionAuditEventRepository.class);
    grants = mock(SuperAdminGrantStore.class);
    service = new CategoryService(categories, audits, grants);
    when(audits.save(any(ContributionAuditEvent.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(categories.save(any(ContributionCategory.class))).thenAnswer(invocation -> {
      ContributionCategory category = invocation.getArgument(0);
      if (category.getId() == null) {
        setId(category, 7L);
      }
      return category;
    });
  }

  private static void setId(ContributionCategory category, long id) throws Exception {
    var field = ContributionCategory.class.getDeclaredField("id");
    field.setAccessible(true);
    field.set(category, id);
  }

  private static ScopeResolver.VerifiedCaller caller(String subject, String church) {
    return new ScopeResolver.VerifiedCaller(subject, Set.of(church), true);
  }

  private static CategoryService.CategoryInput input(String name, String type,
      String currency, Boolean active, Long min, Long max) {
    return new CategoryService.CategoryInput(name, type, currency, active, min, max);
  }

  private static ContributionCategory existing(boolean active) throws Exception {
    ContributionCategory category = new ContributionCategory(1L, "Harvest",
        ContributionCategory.CategoryType.CUSTOM_OTHER, ContributionCategory.Currency.NGN,
        active, 100L, 1_000L);
    setId(category, 7L);
    return category;
  }

  private void assertCreateRejected(CategoryService.CategoryInput bad, String field) {
    var caller = caller("admin-1", "1");
    var roles = Set.of("church-admin");
    ErrorHandler.ValidationFailedException ex =
        assertThrows(ErrorHandler.ValidationFailedException.class,
            () -> service.create(caller, roles, 1L, bad, null));
    assertEquals(field, ex.fieldName());
  }

  @Test
  void createNormalizesNameTypeAndCurrency() {
    ContributionCategory saved = service.create(caller("admin-1", "1"),
        Set.of("church-admin"), 1L,
        input("  Harvest Giving  ", "Custom-Other", "ngn", null, 100L, 1_000L), "SETUP");

    assertEquals("Harvest Giving", saved.getName());
    assertEquals(ContributionCategory.CategoryType.CUSTOM_OTHER, saved.getType());
    assertEquals(ContributionCategory.Currency.NGN, saved.getCurrency());
    assertFalse(saved.isActive());
    ArgumentCaptor<ContributionAuditEvent> audit =
        ArgumentCaptor.forClass(ContributionAuditEvent.class);
    verify(audits).save(audit.capture());
    assertEquals("CATEGORY_CREATED", audit.getValue().getAction());
    assertEquals("SETUP", audit.getValue().getReasonCode());
  }

  @Test
  void createAndUpdateRejectStoredButNonNgnCurrency() throws Exception {
    var caller = caller("admin-1", "1");
    var roles = Set.of("church-admin");
    var gbp = assertThrows(CurrencyUnsupportedException.class, () -> service.create(
        caller, roles, 1L, input("Harvest Giving", "tithe", "GBP", true, null, null), "SETUP"));
    assertEquals("GBP", gbp.currency());
    when(categories.findByChurchIdAndId(1L, 7L)).thenReturn(Optional.of(existing(true)));
    var usd = assertThrows(CurrencyUnsupportedException.class, () -> service.update(
        caller, roles, 1L, 7L, input("Harvest", "custom-other", "USD", true, null, null), null));
    assertEquals("USD", usd.currency());
    verify(categories, never()).save(any());
    verify(audits, never()).save(any());
  }

  @Test
  void listKeepsStoredNonNgnRowsReadable() {
    ContributionCategory stored = new ContributionCategory(1L, "Mission",
        ContributionCategory.CategoryType.OFFERING, ContributionCategory.Currency.GBP,
        true, null, null);
    when(categories.findByChurchId(1L)).thenReturn(List.of(stored));

    assertEquals(List.of(stored), service.list(caller("admin-1", "1"),
        Set.of("church-admin"), 1L, null));
  }

  @Test
  void createAsSuperAdminRoleOrGrantSkipsScopeCheck() {
    assertTrue(service.create(caller("root-1", "9"), Set.of("super-admin"), 1L,
        input("Tithe", "tithe", "NGN", true, null, null), null).isActive());
    when(grants.isSuperAdmin("root-2")).thenReturn(true);
    assertTrue(service.create(caller("root-2", "9"), null, 1L,
        input("Offering", "offering", "NGN", true, null, null), null).isActive());
  }

  @Test
  void nonAdminRolesAndMissingCallerAreDenied() {
    assertThrows(ErrorHandler.ForbiddenException.class, () -> service.list(
        caller("member-1", "1"), Set.of("member"), 1L, null));
    assertThrows(ErrorHandler.ForbiddenException.class, () -> service.list(
        caller("admin-1", "1"), null, 1L, null));
    assertThrows(ErrorHandler.ForbiddenException.class, () -> service.list(
        caller("admin-1", "2"), Set.of("church-admin"), 1L, null));
    assertThrows(ErrorHandler.NoIdentityException.class, () -> service.list(
        null, Set.of("church-admin"), 1L, null));
    assertThrows(ErrorHandler.NoIdentityException.class, () -> service.list(
        new ScopeResolver.VerifiedCaller(null, Set.of("1"), true),
        Set.of("church-admin"), 1L, null));
    assertThrows(ErrorHandler.NoIdentityException.class, () -> service.list(
        new ScopeResolver.VerifiedCaller("  ", Set.of("1"), true),
        Set.of("church-admin"), 1L, null));
  }

  @Test
  void missingChurchIdIsValidationFailure() {
    ErrorHandler.ValidationFailedException ex =
        assertThrows(ErrorHandler.ValidationFailedException.class, () -> service.list(
            caller("admin-1", "1"), Set.of("church-admin"), null, null));
    assertEquals("churchId", ex.fieldName());
  }

  @Test
  void createRejectsMissingNameTypeCurrencyAndBadBounds() {
    assertCreateRejected(input(null, "tithe", "NGN", null, null, null), "name");
    assertCreateRejected(input("  ", "tithe", "NGN", null, null, null), "name");
    assertCreateRejected(input("x".repeat(101), "tithe", "NGN", null, null, null), "name");
    assertCreateRejected(input("Harvest", null, "NGN", null, null, null), "type");
    assertCreateRejected(input("Harvest", " ", "NGN", null, null, null), "type");
    assertCreateRejected(input("Harvest", "weekly", "NGN", null, null, null), "type");
    assertCreateRejected(input("Harvest", "tithe", null, null, null, null), "currency");
    assertCreateRejected(input("Harvest", "tithe", "NGN", null, -1L, null), "minAmountMinor");
    assertCreateRejected(input("Harvest", "tithe", "NGN", null, null, -1L), "minAmountMinor");
    assertCreateRejected(input("Harvest", "tithe", "NGN", null, 200L, 100L), "maxAmountMinor");
  }

  @Test
  void nullInputsAreRejected() {
    assertThrows(NullPointerException.class, () -> service.create(
        caller("admin-1", "1"), Set.of("church-admin"), 1L, null, null));
    assertThrows(NullPointerException.class, () -> service.update(
        caller("admin-1", "1"), Set.of("church-admin"), 1L, 7L, null, null));
  }

  @Test
  void updateRequiresCategoryIdAndScopedRow() {
    var caller = caller("admin-1", "1");
    var roles = Set.of("church-admin");
    var good = input("Harvest", "custom-other", "NGN", true, null, null);
    ErrorHandler.ValidationFailedException ex =
        assertThrows(ErrorHandler.ValidationFailedException.class,
            () -> service.update(caller, roles, 1L, null, good, null));
    assertEquals("categoryId", ex.fieldName());
    when(categories.findByChurchIdAndId(1L, 7L)).thenReturn(Optional.empty());
    when(categories.existsById(7L)).thenReturn(true);
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> service.update(caller, roles, 1L, 7L, good, null));
  }

  @Test
  void activateAndDeactivateFlipTheFlagAndAudit() throws Exception {
    when(categories.findByChurchIdAndId(1L, 7L)).thenReturn(Optional.of(existing(false)));
    ContributionCategory activated = service.activate(caller("admin-1", "1"),
        Set.of("church-admin"), 1L, 7L, "LAUNCH");
    assertTrue(activated.isActive());
    when(categories.findByChurchIdAndId(1L, 7L)).thenReturn(Optional.of(existing(true)));
    ContributionCategory deactivated = service.deactivate(caller("admin-1", "1"),
        Set.of("church-admin"), 1L, 7L, "CLOSED");
    assertFalse(deactivated.isActive());
    ArgumentCaptor<ContributionAuditEvent> audit =
        ArgumentCaptor.forClass(ContributionAuditEvent.class);
    verify(audits, times(2)).save(audit.capture());
    assertEquals("CATEGORY_ACTIVATED", audit.getAllValues().get(0).getAction());
    assertEquals("CATEGORY_DEACTIVATED", audit.getAllValues().get(1).getAction());
  }

  @Test
  void listFiltersByActiveWhenGiven() throws Exception {
    ContributionCategory row = existing(true);
    when(categories.findByChurchId(1L)).thenReturn(List.of(row));
    when(categories.findByChurchIdAndActive(1L, true)).thenReturn(List.of(row));
    when(categories.findByChurchIdAndActive(1L, false)).thenReturn(List.of());
    var caller = caller("admin-1", "1");
    var roles = Set.of("church-admin");
    assertEquals(1, service.list(caller, roles, 1L, null).size());
    assertEquals(1, service.list(caller, roles, 1L, true).size());
    assertTrue(service.list(caller, roles, 1L, false).isEmpty());
  }

  @Test
  void updateMutatesManagedRowWithoutNewIdentity() throws Exception {
    ContributionCategory managed = existing(true);
    when(categories.findByChurchIdAndId(1L, 7L)).thenReturn(Optional.of(managed));
    var caller = caller("admin-1", "1");
    var roles = Set.of("church-admin");

    ContributionCategory saved = service.update(caller, roles, 1L, 7L,
        input("Harvest", "custom-other", "NGN", true, null, null), null);

    assertSame(managed, saved);
    assertEquals(7L, saved.getId());
    ArgumentCaptor<ContributionCategory> savedRow =
        ArgumentCaptor.forClass(ContributionCategory.class);
    verify(categories).save(savedRow.capture());
    assertSame(managed, savedRow.getValue());
    assertEquals(7L, savedRow.getValue().getId());
  }

  @Test
  void setActiveMutatesManagedRowWithoutNewIdentity() throws Exception {
    ContributionCategory managed = existing(false);
    when(categories.findByChurchIdAndId(1L, 7L)).thenReturn(Optional.of(managed));

    ContributionCategory saved = service.activate(caller("admin-1", "1"),
        Set.of("church-admin"), 1L, 7L, "LAUNCH");

    assertSame(managed, saved);
    assertEquals(7L, saved.getId());
    assertTrue(saved.isActive());
  }

  @Test
  void saveLockRaceIsRetryable() throws Exception {
    when(categories.findByChurchIdAndId(1L, 7L)).thenReturn(Optional.of(existing(true)));
    doThrow(new org.springframework.orm.ObjectOptimisticLockingFailureException(
        ContributionCategory.class, 7L)).when(categories).save(any());
    var caller = caller("admin-1", "1");

    assertThrows(ErrorHandler.RetryableFaultException.class, () -> service.update(caller,
        Set.of("church-admin"), 1L, 7L, input("Harvest", "custom-other", "NGN", true, null, null),
        null));
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> service.activate(caller, Set.of("church-admin"), 1L, 7L, null));
  }

  @Test
  void auditOutboxWaitsForCommitWhenSynchronizationActive() {
    TransactionSynchronizationManager.initSynchronization();
    try {
      service.create(caller("admin-1", "1"), Set.of("church-admin"), 1L,
          input("Harvest", "tithe", "NGN", true, null, null), null);
      List<TransactionSynchronization> pending =
          TransactionSynchronizationManager.getSynchronizations();
      assertEquals(1, pending.size());
      pending.forEach(TransactionSynchronization::afterCommit);
    } finally {
      TransactionSynchronizationManager.clearSynchronization();
    }
  }
}
