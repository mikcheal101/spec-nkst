package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import ledger.config.ErrorHandler;
import ledger.domain.AuditEvent;
import ledger.domain.RedactionService;
import ledger.repository.ScopedAuditQuery;
import ledger.security.ScopeResolver;
import ledger.service.AuditReadService;
import ledger.service.RedactionEgressHook;
import ledger.service.SuperAdminGrantStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// Focused read-path tests for 021-audit-log-ledger. No Spring, no Docker.
@ExtendWith(MockitoExtension.class)
class AuditReadServiceTest {

  // Synthetic redaction fixture. Bearer-shaped so it exercises the
  // isSensitiveValue path, but matches no real provider key format
  // (Stripe-shaped fixtures trip push protection).
  private static final String SECRET = "Bearer fixture-redaction-token-001";

  @Mock
  private ScopedAuditQuery scoped;

  private final ObjectMapper mapper = new ObjectMapper();

  private AuditReadService service;

  @BeforeEach
  void setUp() {
    RedactionEgressHook egress = new RedactionEgressHook(new RedactionService(mapper), mapper);
    service = new AuditReadService(scoped, egress, mapper);
  }

  @Test
  void scopeMismatchDeniesBeforeQuery() {
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> service.list(Map.of("church_id", "9"), caller()));
    verifyNoInteractions(scoped);
  }

  @Test
  void inScopeMissThrowsEventNotFound() {
    UUID id = UUID.randomUUID();
    when(scoped.findByEventIdInScope(any(ScopeResolver.VerifiedCaller.class), eq(id)))
        .thenReturn(Optional.empty());

    AuditReadService.EventNotFoundException missing = assertThrows(
        AuditReadService.EventNotFoundException.class,
        () -> service.readById(id.toString(), caller()));

    assertEquals(404, missing.statusCode());
  }

  @Test
  void listParsesAllFr028Filters() {
    UUID correlation = UUID.randomUUID();
    Map<String, String> filters = new HashMap<>(Map.of(
        "actor_id", "actor-1", "target_type", "member", "target_id", "target-9",
        "category", "security", "action", "ROLE_UPDATE", "outcome", "success",
        "correlation_id", correlation.toString(), "page", "2", "size", "10"));
    filters.put("from", "2026-01-01T00:00:00Z");
    filters.put("to", "2026-02-01T00:00:00Z");
    when(scoped.list(any(ScopeResolver.VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class), anyInt(), anyInt())).thenReturn(List.of());
    when(scoped.count(any(ScopeResolver.VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class))).thenReturn(0L);

    JsonNode page = service.list(filters, caller());

    ArgumentCaptor<ScopedAuditQuery.Filters> parsed =
        ArgumentCaptor.forClass(ScopedAuditQuery.Filters.class);
    verify(scoped).list(any(ScopeResolver.VerifiedCaller.class), parsed.capture(),
        eq(10), eq(10));
    ScopedAuditQuery.Filters value = parsed.getValue();
    assertEquals("actor-1", value.actorId());
    assertEquals(AuditEvent.TargetType.MEMBER, value.targetType());
    assertEquals("target-9", value.targetId());
    assertEquals(AuditEvent.Category.SECURITY, value.category());
    assertEquals("ROLE_UPDATE", value.action());
    assertEquals(AuditEvent.Outcome.SUCCESS, value.outcome());
    assertEquals(correlation, value.correlationId());
    assertEquals(Instant.parse("2026-01-01T00:00:00Z"), value.from());
    assertEquals(Instant.parse("2026-02-01T00:00:00Z"), value.to());
    assertEquals(2, page.path("page").asInt());
    assertEquals(10, page.path("size").asInt());
  }

  @Test
  void invertedRangeThrowsValidationFailedForTo() {
    Map<String, String> filters = Map.of(
        "from", "2026-02-01T00:00:00Z", "to", "2026-01-01T00:00:00Z");

    ErrorHandler.ValidationFailedException failed = assertThrows(
        ErrorHandler.ValidationFailedException.class,
        () -> service.list(filters, caller()));

    assertEquals("to", failed.fieldName());
    verifyNoInteractions(scoped);
  }

  @Test
  void badEnumValueThrowsValidationFailed() {
    ErrorHandler.ValidationFailedException failed = assertThrows(
        ErrorHandler.ValidationFailedException.class,
        () -> service.list(Map.of("outcome", "bogus"), caller()));

    assertEquals("outcome", failed.fieldName());
    verifyNoInteractions(scoped);
  }

  @Test
  void cursorParamsFailValidationInsteadOfSilentNull() {
    for (String key : new String[] {"cursor", "after_sequence", "afterSequence"}) {
      ErrorHandler.ValidationFailedException failed = assertThrows(
          ErrorHandler.ValidationFailedException.class,
          () -> service.list(Map.of(key, "abc"), caller()));

      assertEquals(key, failed.fieldName());
    }
    verifyNoInteractions(scoped);
  }

  @Test
  void pageAndSizeClamp() {
    when(scoped.list(any(ScopeResolver.VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class), anyInt(), anyInt())).thenReturn(List.of());
    when(scoped.count(any(ScopeResolver.VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class))).thenReturn(0L);

    JsonNode page = service.list(Map.of("page", "3", "size", "500"), caller());

    verify(scoped).list(any(ScopeResolver.VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class), eq(200), eq(100));
    assertEquals(3, page.path("page").asInt());
    assertEquals(100, page.path("size").asInt());
  }

  @Test
  void listDefaultsToFirstPageOfTwenty() {
    when(scoped.list(any(ScopeResolver.VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class), anyInt(), anyInt())).thenReturn(List.of());
    when(scoped.count(any(ScopeResolver.VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class))).thenReturn(0L);

    JsonNode page = service.list(Map.of(), caller());

    verify(scoped).list(any(ScopeResolver.VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class), eq(0), eq(20));
    assertEquals(1, page.path("page").asInt());
    assertEquals(20, page.path("size").asInt());
  }

  @Test
  void invalidWindowThrowsValidationFailed() {
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.list(Map.of("page", "0"), caller()));
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.list(Map.of("size", "0"), caller()));
    verifyNoInteractions(scoped);
  }

  @Test
  void superAdminReadByIdSearchesGrantedChurches() {
    UUID id = UUID.randomUUID();
    AuditEvent found = event(id, 8L, "{\"ok\":true}");
    service.issueGrant(grant("root", "7", "8"));
    when(scoped.findByEventIdInScope(any(ScopeResolver.VerifiedCaller.class), eq(id)))
        .thenAnswer(call -> {
          ScopeResolver.VerifiedCaller used = call.getArgument(0);
          return used.churchIds().contains("8") ? Optional.of(found) : Optional.empty();
        });

    JsonNode node = service.readByIdAsSuperAdmin(id.toString(), "root");

    assertEquals(id.toString(), node.path("event_id").asText());
    verify(scoped, times(2))
        .findByEventIdInScope(any(ScopeResolver.VerifiedCaller.class), eq(id));
  }

  @Test
  void superAdminReadByIdProbesFullCoverSetOnMiss() {
    UUID id = UUID.randomUUID();
    service.issueGrant(grant("root", "7", "8"));
    when(scoped.findByEventIdInScope(any(ScopeResolver.VerifiedCaller.class), eq(id)))
        .thenReturn(Optional.empty());

    assertThrows(AuditReadService.EventNotFoundException.class,
        () -> service.readByIdAsSuperAdmin(id.toString(), "root"));

    verify(scoped, times(2))
        .findByEventIdInScope(any(ScopeResolver.VerifiedCaller.class), eq(id));
  }

  @Test
  void superAdminReadByIdMissThrowsNotFound() {
    UUID id = UUID.randomUUID();
    service.issueGrant(grant("root", "7"));
    when(scoped.findByEventIdInScope(any(ScopeResolver.VerifiedCaller.class), eq(id)))
        .thenReturn(Optional.empty());

    assertThrows(AuditReadService.EventNotFoundException.class,
        () -> service.readByIdAsSuperAdmin(id.toString(), "root"));
  }

  @Test
  void superAdminListDelegatesToGrantedChurch() {
    AuditEvent found = event(UUID.randomUUID(), 7L, "{\"ok\":true}");
    service.issueGrant(grant("root", "7"));
    when(scoped.list(any(ScopeResolver.VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class), anyInt(), anyInt()))
        .thenReturn(List.of(found));
    when(scoped.count(any(ScopeResolver.VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class))).thenReturn(1L);

    JsonNode page = service.listAsSuperAdmin(Map.of("church_id", "7"), "root");

    assertEquals(1, page.path("total").asInt());
    ArgumentCaptor<ScopeResolver.VerifiedCaller> used =
        ArgumentCaptor.forClass(ScopeResolver.VerifiedCaller.class);
    verify(scoped).list(used.capture(), any(ScopedAuditQuery.Filters.class), eq(0), eq(20));
    assertEquals(Set.of("7"), used.getValue().churchIds());
  }

  @Test
  void superAdminDeniedWithoutGrantOrChurch() {
    UUID id = UUID.randomUUID();
    service.issueGrant(grant("root", "7"));

    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> service.listAsSuperAdmin(Map.of("church_id", "7"), "stranger"));
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> service.listAsSuperAdmin(Map.of(), "root"));
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> service.readByIdAsSuperAdmin(id.toString(), "stranger"));
    verifyNoInteractions(scoped);
  }

  @Test
  void readByIdReturnsRedactedSnakeCase() throws Exception {
    UUID id = UUID.randomUUID();
    when(scoped.findByEventIdInScope(any(ScopeResolver.VerifiedCaller.class), eq(id)))
        .thenReturn(Optional.of(event(id, 7L, SECRET)));

    JsonNode node = service.readById(id.toString(), caller());

    assertEquals("[REDACTED]", node.path("before_json").asText());
    assertEquals(id.toString(), node.path("event_id").asText());
    assertFalse(mapper.writeValueAsString(node).contains(SECRET));
  }

  private ScopeResolver.VerifiedCaller caller() {
    return new ScopeResolver.VerifiedCaller("alice", Set.of("7"), true);
  }

  private SuperAdminGrantStore.SuperAdminGrant grant(String admin, String... churches) {
    return new SuperAdminGrantStore.SuperAdminGrant(admin, Set.of(churches),
        "incident review", LocalDate.now(ZoneOffset.UTC).plusDays(1), false,
        SuperAdminGrantStore.GRANT_ISSUER);
  }

  private AuditEvent event(UUID id, long church, String beforeJson) {
    Instant now = Instant.parse("2026-01-05T10:00:00Z");
    return new AuditEvent(id, now, now, church, "producer", "MEMBER_ROLE_UPDATED",
        "actor-1", "ADMIN", "7", AuditEvent.TargetType.MEMBER, "target-9",
        AuditEvent.Category.SECURITY, "ROLE_UPDATE", "iam-service", UUID.randomUUID(),
        AuditEvent.Outcome.SUCCESS, 1, "key-" + id, beforeJson, "{\"ok\":true}",
        "prior", "hash");
  }
}
