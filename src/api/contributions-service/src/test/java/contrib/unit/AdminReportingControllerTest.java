package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import contrib.config.ErrorHandler;
import contrib.controller.AdminReportingController;
import contrib.domain.Contribution;
import contrib.security.ScopeResolver;
import contrib.service.ReportingService;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;

// Unit checks for AdminReportingController: filter forwarding and caller binding.
class AdminReportingControllerTest {

  private ReportingService reporting;
  private AdminReportingController controller;

  @BeforeEach
  void setUp() {
    reporting = mock(ReportingService.class);
    controller = new AdminReportingController(reporting);
  }

  private static TestingAuthenticationToken caller(String name, String... authorities) {
    TestingAuthenticationToken token =
        new TestingAuthenticationToken(name, null, authorities);
    token.setAuthenticated(true);
    return token;
  }

  @SuppressWarnings("unchecked")
  private Map<String, String> capturedFilters() {
    ArgumentCaptor<Map<String, String>> filters = ArgumentCaptor.forClass(Map.class);
    verify(reporting).records(filters.capture(), any(ScopeResolver.VerifiedCaller.class));
    clearInvocations(reporting);
    return filters.getValue();
  }

  @Test
  void constructorRejectsNullService() {
    assertThrows(NullPointerException.class, () -> new AdminReportingController(null));
  }

  @Test
  void recordsForwardsEveryFilter() {
    List<Contribution> records = List.of();
    when(reporting.records(anyMap(), any(ScopeResolver.VerifiedCaller.class)))
        .thenReturn(records);

    List<Contribution> result = controller.records("9", "settled",
        "2026-12-01T00:00:00Z", "2026-12-09T00:00:00Z", caller("admin-1", "ROLE_CHURCH_7"));

    assertSame(records, result);
    assertEquals(Map.of(
        "category_id", "9",
        "status", "settled",
        "from", "2026-12-01T00:00:00Z",
        "to", "2026-12-09T00:00:00Z"), capturedFilters());
  }

  @Test
  void recordsOmitsNullAndBlankFilters() {
    when(reporting.records(anyMap(), any(ScopeResolver.VerifiedCaller.class)))
        .thenReturn(List.of());

    controller.records(null, "  ", "", null, caller("admin-1", "ROLE_CHURCH_7"));

    assertTrue(capturedFilters().isEmpty());

    controller.records("  ", " ", "", "   ", caller("admin-1", "ROLE_CHURCH_7"));

    assertTrue(capturedFilters().isEmpty());
  }

  @Test
  void recordsKeepsEachFilterIndependently() {
    when(reporting.records(anyMap(), any(ScopeResolver.VerifiedCaller.class)))
        .thenReturn(List.of());
    TestingAuthenticationToken admin = caller("admin-1", "ROLE_CHURCH_7");

    controller.records("9", null, null, null, admin);
    assertEquals(Map.of("category_id", "9"), capturedFilters());

    controller.records(null, "settled", null, null, admin);
    assertEquals(Map.of("status", "settled"), capturedFilters());

    controller.records(null, null, "from-x", null, admin);
    assertEquals(Map.of("from", "from-x"), capturedFilters());

    controller.records(null, null, null, "to-y", admin);
    assertEquals(Map.of("to", "to-y"), capturedFilters());
  }

  @Test
  void totalsReturnsServiceSubtotals() {
    when(reporting.totals(any(ScopeResolver.VerifiedCaller.class)))
        .thenReturn(Map.of("NGN", 1500L));

    assertEquals(Map.of("NGN", 1500L), controller.totals(caller("admin-1", "ROLE_CHURCH_7")));
  }

  @Test
  void callerIsBoundFromAuthentication() {
    TestingAuthenticationToken token = caller(" admin-7 ", "ROLE_CHURCH_7");
    token.setDetails(Map.of("churchIds", List.of("8")));
    when(reporting.totals(any(ScopeResolver.VerifiedCaller.class))).thenReturn(Map.of());

    controller.totals(token);

    ArgumentCaptor<ScopeResolver.VerifiedCaller> bound =
        ArgumentCaptor.forClass(ScopeResolver.VerifiedCaller.class);
    verify(reporting).totals(bound.capture());
    assertEquals("admin-7", bound.getValue().subject());
    assertEquals(Set.of("7", "8"), bound.getValue().churchIds());
    assertTrue(bound.getValue().verified());
  }

  @Test
  void missingCallerFailsClosed() {
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> controller.totals(null));

    Authentication unauthenticated = mock(Authentication.class);
    when(unauthenticated.getName()).thenReturn("member-1");
    when(unauthenticated.isAuthenticated()).thenReturn(false);
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> controller.records(null, null, null, null, unauthenticated));

    Authentication unnamed = mock(Authentication.class);
    when(unnamed.isAuthenticated()).thenReturn(true);
    when(unnamed.getName()).thenReturn(null);
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> controller.records(null, null, null, null, unnamed));

    Authentication blank = mock(Authentication.class);
    when(blank.isAuthenticated()).thenReturn(true);
    when(blank.getName()).thenReturn("   ");
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> controller.records(null, null, null, null, blank));

    verifyNoInteractions(reporting);
  }
}
