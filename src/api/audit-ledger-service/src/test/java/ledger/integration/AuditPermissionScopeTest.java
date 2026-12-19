package ledger.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import ledger.config.ErrorHandler;
import ledger.domain.AuditEvent;
import ledger.domain.RedactionService;
import ledger.repository.ScopedAuditQuery;
import ledger.security.ScopeResolver;
import ledger.security.ScopeResolver.VerifiedCaller;
import ledger.service.AuditReadGuard;
import ledger.service.AuditReadService;
import ledger.service.RedactionEgressHook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// T075 [US3]: AUDIT_READ scope, holder, and denial (FR-043a).
// The permission is seeded as read only and no default role holds it.
// A read without it is denied before any query. A read with it and a church
// scope succeeds. A foreign church is denied. The subtree set reaches the query.
@ExtendWith(MockitoExtension.class)
class AuditPermissionScopeTest {

  static final String AUDIT_READ = "AUDIT:READ";
  static final Path PERMISSION_BASELINE = Path.of("..", "auth", "src", "main", "resources",
      "seed", "canonical-baseline.json");

  @Mock
  private ScopedAuditQuery scoped;

  private final ObjectMapper mapper = new ObjectMapper();

  private AuditPermissionGate gate;

  @BeforeEach
  void setUp() {
    RedactionEgressHook egress = new RedactionEgressHook(new RedactionService(mapper), mapper);
    gate = new AuditPermissionGate(new AuditReadService(scoped, egress, mapper));
  }

  @Test
  void auditReadPermissionIsSeededReadOnlyAndHeldByNoDefaultRole() throws Exception {
    JsonNode baseline = mapper.readTree(Files.readString(PERMISSION_BASELINE));

    JsonNode auditRead = null;
    for (JsonNode permission : baseline.path("permissions")) {
      if (AUDIT_READ.equals(permission.path("key").asText())) {
        auditRead = permission;
      }
    }
    assertNotNull(auditRead, "canonical permission key seeded");
    assertEquals("AUDIT", auditRead.path("resource").asText(), "resource is AUDIT");
    assertEquals("READ", auditRead.path("action").asText(), "action is READ only");
    int permissionId = auditRead.path("id").asInt();
    assertTrue(permissionId > 0, "seeded permission has an id");
    for (JsonNode rolePermission : baseline.path("rolePermissions")) {
      assertNotEquals(permissionId, rolePermission.path("permissionId").asInt(),
          "no default role holds AUDIT_READ");
    }
  }

  @Test
  void readWithoutAuditReadPermissionIsDeniedBeforeAnyQuery() {
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> gate.read(Set.of("ROLE_CHURCH_101"), caller("101"), null));

    assertEquals(0, gate.returned());
    verifyNoInteractions(scoped);
  }

  @Test
  void blankOrForeignAuditAuthorityIsDenied() {
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> gate.read(Set.of("   "), caller("101"), null));
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> gate.read(Set.of("AUDIT:WRITE"), caller("101"), null));

    assertEquals(0, gate.returned());
    verifyNoInteractions(scoped);
  }

  @Test
  void readWithAuditReadPermissionAndScopeSucceeds() {
    AuditEvent row = event(UUID.randomUUID(), 101L);
    when(scoped.list(any(VerifiedCaller.class), any(ScopedAuditQuery.Filters.class),
        anyInt(), anyInt())).thenReturn(List.of(row));
    when(scoped.count(any(VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class))).thenReturn(1L);

    JsonNode page = gate.read(Set.of(AUDIT_READ), caller("101"), "101");

    assertEquals(1, page.path("events").size());
    assertEquals(1, gate.returned());
    ArgumentCaptor<VerifiedCaller> used = ArgumentCaptor.forClass(VerifiedCaller.class);
    verify(scoped).list(used.capture(), any(ScopedAuditQuery.Filters.class), anyInt(), anyInt());
    assertEquals(Set.of("101"), used.getValue().churchIds());
  }

  @Test
  void readWithPermissionAndSubtreeIsScopedToSubtree() {
    when(scoped.list(any(VerifiedCaller.class), any(ScopedAuditQuery.Filters.class),
        anyInt(), anyInt())).thenReturn(List.of());
    when(scoped.count(any(VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class))).thenReturn(0L);

    gate.read(Set.of(AUDIT_READ), caller("101", "102"), "102");

    ArgumentCaptor<VerifiedCaller> used = ArgumentCaptor.forClass(VerifiedCaller.class);
    verify(scoped).list(used.capture(), any(ScopedAuditQuery.Filters.class), anyInt(), anyInt());
    assertEquals(Set.of("101", "102"), used.getValue().churchIds());
  }

  @Test
  void readWithPermissionButForeignChurchIsDenied() {
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> gate.read(Set.of(AUDIT_READ), caller("101"), "202"));

    assertEquals(0, gate.returned());
    verifyNoInteractions(scoped);
  }

  @Test
  void readWithPermissionButNoChurchScopeIsDenied() {
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> gate.read(Set.of(AUDIT_READ), caller(), null));
    verifyNoInteractions(scoped);
  }

  @Test
  void subtreeResolvesEveryVerifiedChurchInAscendingOrder() {
    ScopedAuditQuery query = new ScopedAuditQuery(null);

    assertEquals(List.of(101L, 102L, 103L),
        query.scopedChurchIds(new VerifiedCaller("a", Set.of("103", "101", "102"), true)));
    assertEquals(List.of(7L),
        query.scopedChurchIds(new VerifiedCaller("a", Set.of("7"), true)));
  }

  @Test
  void scopeDeniesMissingUnverifiedEmptyBlankAndNonNumeric() {
    ScopedAuditQuery query = new ScopedAuditQuery(null);

    assertThrows(ScopeResolver.ScopeDeniedException.class, () -> query.scopedChurchIds(null));
    assertThrows(ScopeResolver.ScopeDeniedException.class,
        () -> query.scopedChurchIds(new VerifiedCaller("a", Set.of("7"), false)));
    assertThrows(ScopeResolver.ScopeDeniedException.class,
        () -> query.scopedChurchIds(new VerifiedCaller("a", Set.of(), true)));
    assertThrows(ScopeResolver.ScopeDeniedException.class,
        () -> query.scopedChurchIds(new VerifiedCaller("a", Set.of("  "), true)));
    assertThrows(ScopeResolver.ScopeDeniedException.class,
        () -> query.scopedChurchIds(new VerifiedCaller("a", Set.of("not-a-church"), true)));
  }

  private VerifiedCaller caller(String... churches) {
    return new VerifiedCaller("alice", Set.of(churches), true);
  }

  private AuditEvent event(UUID id, long churchId) {
    Instant now = Instant.parse("2026-01-05T10:00:00Z");
    return new AuditEvent(id, now, now, churchId, "producer", "MEMBER_ROLE_UPDATED",
        "actor-1", "ADMIN", "101", AuditEvent.TargetType.MEMBER, "target-9",
        AuditEvent.Category.SECURITY, "ROLE_UPDATE", "iam-service", UUID.randomUUID(),
        AuditEvent.Outcome.SUCCESS, 1, "key-" + id, null, "{\"ok\":true}",
        "prior-" + id, "hash-" + id);
  }

  // Decision table for the AUDIT_READ gate: the production authority guard
  // first, then church scope, then the scoped read. It records returned rows
  // for zero-leak checks.
  static final class AuditPermissionGate {

    private final AuditReadService service;
    private int returned;

    AuditPermissionGate(AuditReadService service) {
      this.service = service;
    }

    JsonNode read(Set<String> authorities, VerifiedCaller caller, String requestedChurch) {
      requirePermission(authorities);
      requireScope(caller, requestedChurch);
      Map<String, String> query =
          requestedChurch == null ? Map.of() : Map.of("church_id", requestedChurch);
      JsonNode page = service.list(query, caller);
      returned += page.path("events").size();
      return page;
    }

    int returned() {
      return returned;
    }

    private void requirePermission(Set<String> authorities) {
      List<GrantedAuthority> granted = authorities == null ? List.of()
          : authorities.stream().map(name -> (GrantedAuthority) () -> name).toList();
      TestingAuthenticationToken token =
          new TestingAuthenticationToken("alice", null, granted);
      token.setAuthenticated(true);
      AuditReadGuard.requireAuditRead(token);
    }

    private void requireScope(VerifiedCaller caller, String requestedChurch) {
      if (caller == null || !caller.verified() || caller.churchIds().isEmpty()) {
        throw new ErrorHandler.ScopeDeniedException();
      }
      if (requestedChurch != null && !caller.churchIds().contains(requestedChurch)) {
        throw new ErrorHandler.ScopeDeniedException();
      }
    }
  }
}
