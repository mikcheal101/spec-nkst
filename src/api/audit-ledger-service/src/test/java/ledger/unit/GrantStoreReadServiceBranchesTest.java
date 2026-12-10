package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentMap;
import ledger.config.ErrorHandler;
import ledger.domain.RedactionService;
import ledger.repository.ScopedAuditQuery;
import ledger.security.ScopeResolver;
import ledger.service.AuditReadService;
import ledger.service.RedactionEgressHook;
import ledger.service.SuperAdminGrantStore;
import ledger.service.SuperAdminGrantStore.SuperAdminGrant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// Covers JaCoCo branch gaps in SuperAdminGrantStore and AuditReadService
// left by SuperAdminGrantStoreTest and AuditReadServiceTest. No Spring, no Docker.
@ExtendWith(MockitoExtension.class)
class GrantStoreReadServiceBranchesTest {

  @Mock
  private ScopedAuditQuery scoped;

  private final ObjectMapper mapper = new ObjectMapper();

  private AuditReadService service;

  private SuperAdminGrantStore store;

  @BeforeEach
  void setUp() {
    RedactionEgressHook egress = new RedactionEgressHook(new RedactionService(mapper), mapper);
    service = new AuditReadService(scoped, egress, mapper);
    store = new SuperAdminGrantStore();
  }

  @Test
  void issueMalformedGrantsDeny() {
    assertThrows(ErrorHandler.ValidationFailedException.class, () -> store.issueGrant(null));
    SuperAdminGrant hollow = grant("admin-1", Set.of("  ", ""), "p");
    assertThrows(ErrorHandler.ValidationFailedException.class, () -> store.issueGrant(hollow));
  }

  @Test
  void issueNullAndBlankChurchElementsFiltered() {
    SuperAdminGrant shape = mock(SuperAdminGrant.class);
    when(shape.superAdminId()).thenReturn("admin-1");
    when(shape.churchIds()).thenReturn(new HashSet<>(Arrays.asList(null, "  ", " 7 ")));
    when(shape.purpose()).thenReturn("p");
    when(shape.expiryDate()).thenReturn(LocalDate.now(ZoneOffset.UTC).plusDays(1));
    when(shape.issuer()).thenReturn(SuperAdminGrantStore.GRANT_ISSUER);
    store.issueGrant(shape);

    SuperAdminGrant result = store.requireGrant("admin-1", Set.of("7"));

    assertEquals(Set.of("7"), result.churchIds());
  }

  @Test
  void issueNullChurchIdsDeny() {
    SuperAdminGrant shape = mock(SuperAdminGrant.class);
    when(shape.churchIds()).thenReturn(null);

    assertThrows(ErrorHandler.ValidationFailedException.class, () -> store.issueGrant(shape));
  }

  @Test
  void nullAdminGrantUsesEmptyKey() {
    store.issueGrant(new SuperAdminGrant(null, Set.of("7"), "p",
        LocalDate.now(ZoneOffset.UTC).plusDays(1), false, SuperAdminGrantStore.GRANT_ISSUER));

    SuperAdminGrant result = store.requireGrant("", null);

    assertNull(result.superAdminId());
  }

  @Test
  void nullPurposeAndExpiryDeny() {
    store.issueGrant(grant("admin-1", Set.of("7"), null));
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> store.requireGrant("admin-1", Set.of("7")));
    store.issueGrant(new SuperAdminGrant("admin-1", Set.of("7"), "p", null, false,
        SuperAdminGrantStore.GRANT_ISSUER));
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> store.requireGrant("admin-1", Set.of("7")));
  }

  @Test
  void emptyAndNullElementRequestedDeny() {
    store.issueGrant(grant("admin-1", Set.of("7", "8"), "p"));
    Set<String> hole = new HashSet<>(Arrays.asList(null, "7"));

    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> store.requireGrant("admin-1", Set.of()));
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> store.requireGrant("admin-1", hole));
  }

  @Test
  void defensivelyStoredGrantsDeny() throws Exception {
    Field grantsField = SuperAdminGrantStore.class.getDeclaredField("grants");
    grantsField.setAccessible(true);
    var grants = (ConcurrentMap<String, SuperAdminGrant>) grantsField.get(store);
    SuperAdminGrant empty = mock(SuperAdminGrant.class);
    when(empty.superAdminId()).thenReturn("hollow");
    when(empty.churchIds()).thenReturn(Set.of());
    grants.put("hollow", empty);
    SuperAdminGrant missing = mock(SuperAdminGrant.class);
    when(missing.superAdminId()).thenReturn("missing");
    when(missing.churchIds()).thenReturn(null);
    grants.put("missing", missing);
    SuperAdminGrant alias = mock(SuperAdminGrant.class);
    when(alias.superAdminId()).thenReturn("real-admin");
    grants.put("alias", alias);

    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> store.requireGrant("hollow", null));
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> store.requireGrant("missing", null));
    assertThrows(ErrorHandler.ScopeDeniedException.class, () -> store.requireGrant("alias", null));
  }

  @Test
  void unwiredServiceThrowsRetryable() {
    AuditReadService bare = new AuditReadService(new ObjectMapper());
    AuditReadService half = new AuditReadService(scoped, null, mapper);
    ScopeResolver.VerifiedCaller caller = caller();

    assertThrows(ErrorHandler.RetryableFaultException.class, () -> bare.list(Map.of(), caller));
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> bare.readById(UUID.randomUUID().toString(), caller));
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> bare.listAsSuperAdmin(Map.of("church_id", "7"), "root"));
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> bare.readByIdAsSuperAdmin(UUID.randomUUID().toString(), "root"));
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> half.list(Map.of(), caller));
    verifyNoInteractions(scoped);
  }

  @Test
  void stringSubjectOverloadsDenyUnverified() {
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> service.readById(UUID.randomUUID().toString(), "alice"));
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> service.list(Map.of(), "alice"));
    verifyNoInteractions(scoped);
  }

  @Test
  void listNullFiltersDefaults() {
    stubEmptyPage();

    JsonNode page = service.list(null, caller());

    verify(scoped).list(any(ScopeResolver.VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class), eq(0), eq(20));
    assertEquals(1, page.path("page").asInt());
  }

  @Test
  void listMatchingChurchAndBlankFilterProceed() {
    stubEmptyPage();

    JsonNode matched = service.list(Map.of("church_id", "7"), caller());
    JsonNode blanked = service.list(Map.of("actor_id", "   "), caller());

    verify(scoped, times(2)).list(any(ScopeResolver.VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class), eq(0), eq(20));
    assertEquals(1, matched.path("page").asInt());
    assertEquals(0, blanked.path("total").asInt());
  }

  @Test
  void listSingleSidedRangeProceeds() {
    stubEmptyPage();

    service.list(Map.of("from", "2026-01-01T00:00:00Z"), caller());
    service.list(Map.of("to", "2026-02-01T00:00:00Z"), caller());

    verify(scoped, times(2)).list(any(ScopeResolver.VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class), eq(0), eq(20));
  }

  @Test
  void windowOverflowCapsOffset() {
    stubEmptyPage();

    JsonNode page = service.list(Map.of("page", "30000000", "size", "100"), caller());

    verify(scoped).list(any(ScopeResolver.VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class), eq(Integer.MAX_VALUE), eq(100));
    assertEquals(30000000, page.path("page").asInt());
  }

  @Test
  void superAdminChurchDenied() {
    service.issueGrant(grant("root", Set.of("7"), "p"));

    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> service.listAsSuperAdmin(null, "root"));
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> service.listAsSuperAdmin(Map.of("church_id", "abc"), "root"));
    verifyNoInteractions(scoped);
  }

  private SuperAdminGrant grant(String admin, Set<String> churches, String purpose) {
    return new SuperAdminGrant(admin, churches, purpose,
        LocalDate.now(ZoneOffset.UTC).plusDays(1), false, SuperAdminGrantStore.GRANT_ISSUER);
  }

  private ScopeResolver.VerifiedCaller caller() {
    return new ScopeResolver.VerifiedCaller("alice", Set.of("7"), true);
  }

  private void stubEmptyPage() {
    when(scoped.list(any(ScopeResolver.VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class), anyInt(), anyInt())).thenReturn(List.of());
    when(scoped.count(any(ScopeResolver.VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class))).thenReturn(0L);
  }
}
