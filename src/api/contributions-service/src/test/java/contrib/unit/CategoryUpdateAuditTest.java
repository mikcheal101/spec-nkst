package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import contrib.domain.ContributionAuditEvent;
import contrib.domain.ContributionCategory;
import contrib.repository.ContributionAuditEventRepository;
import contrib.repository.ContributionCategoryRepository;
import contrib.security.ScopeResolver;
import contrib.security.SuperAdminGrantStore;
import contrib.service.CategoryService;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

// Update audits: activation, deactivation, and plain edits each get their own
// action, and the reason code defaults or trims before it reaches the audit.
class CategoryUpdateAuditTest {

  private ContributionCategoryRepository categories;
  private ContributionAuditEventRepository audits;
  private CategoryService service;

  @BeforeEach
  void setUp() {
    categories = mock(ContributionCategoryRepository.class);
    audits = mock(ContributionAuditEventRepository.class);
    service = new CategoryService(categories, audits, mock(SuperAdminGrantStore.class));
    when(audits.save(any(ContributionAuditEvent.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(categories.save(any(ContributionCategory.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void activationAuditsActivated() throws Exception {
    assertEquals("CATEGORY_ACTIVATED", update(false, true).getAction());
  }

  @Test
  void deactivationAuditsDeactivated() throws Exception {
    assertEquals("CATEGORY_DEACTIVATED", update(true, false).getAction());
  }

  @Test
  void plainEditAuditsUpdated() throws Exception {
    assertEquals("CATEGORY_UPDATED", update(true, true).getAction());
  }

  @Test
  void nullActiveKeepsExistingState() throws Exception {
    ContributionCategory saved = updateCategory(true, null, "ADMIN_REQUEST");
    assertTrue(saved.isActive());
    assertEquals("CATEGORY_UPDATED", lastAudit().getAction());
  }

  @Test
  void blankReasonCodeDefaultsToAdminRequest() throws Exception {
    updateCategory(true, true, "   ");
    assertEquals("ADMIN_REQUEST", lastAudit().getReasonCode());
  }

  @Test
  void explicitReasonCodeIsTrimmed() throws Exception {
    updateCategory(true, true, "  SEASON_CLOSED  ");
    assertEquals("SEASON_CLOSED", lastAudit().getReasonCode());
  }

  private ContributionAuditEvent update(boolean wasActive, Boolean nowActive)
      throws Exception {
    updateCategory(wasActive, nowActive, "ADMIN_REQUEST");
    return lastAudit();
  }

  private ContributionCategory updateCategory(boolean wasActive, Boolean nowActive,
      String reasonCode) throws Exception {
    ContributionCategory existing = new ContributionCategory(1L, "Harvest",
        ContributionCategory.CategoryType.CUSTOM_OTHER,
        ContributionCategory.Currency.NGN, wasActive, null, null);
    var id = ContributionCategory.class.getDeclaredField("id");
    id.setAccessible(true);
    id.set(existing, 7L);
    when(categories.findByChurchIdAndId(1L, 7L)).thenReturn(Optional.of(existing));
    return service.update(new ScopeResolver.VerifiedCaller("admin-1", Set.of("1"), true),
        Set.of("church-admin"), 1L, 7L,
        new CategoryService.CategoryInput("Harvest", "custom-other", "NGN", nowActive,
            null, null), reasonCode);
  }

  private ContributionAuditEvent lastAudit() {
    ArgumentCaptor<ContributionAuditEvent> audit =
        ArgumentCaptor.forClass(ContributionAuditEvent.class);
    verify(audits).save(audit.capture());
    return audit.getValue();
  }
}
