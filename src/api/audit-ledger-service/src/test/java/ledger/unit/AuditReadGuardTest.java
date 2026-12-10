package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import java.util.Set;
import ledger.config.ErrorHandler;
import ledger.security.ScopeResolver;
import ledger.security.ScopeResolver.VerifiedCaller;
import ledger.service.AuditReadGuard;
import org.junit.jupiter.api.Test;

// Guard tests for 021-audit-log-ledger. No Spring, no Docker.
class AuditReadGuardTest {

  private static VerifiedCaller caller() {
    return new VerifiedCaller("reader-1", Set.of("7"), true);
  }

  @Test
  void scopeMatchPasses() {
    assertEquals("reader-1", AuditReadGuard.verifiedSubject(caller()));
    assertEquals("7", AuditReadGuard.scopeOf(caller()));
    assertEquals("7", ScopeResolver.requireScopeMatch(caller(), "7"));
    assertEquals("7", ScopeResolver.requireScopeMatch(caller(), "  7  "));
    assertEquals("7", AuditReadGuard.requestedChurch(Map.of("church_id", "7")));
  }

  @Test
  void scopeMismatchDenies() {
    assertThrows(ScopeResolver.ScopeDeniedException.class,
        () -> ScopeResolver.requireScopeMatch(caller(), "9"));
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> AuditReadGuard.churchNumber("not-a-church"));
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> AuditReadGuard.scopeOf(AuditReadGuard.unverified("reader-1")));
  }

  @Test
  void missingScopeDenies() {
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> AuditReadGuard.verifiedSubject(null));
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> AuditReadGuard.verifiedSubject(new VerifiedCaller("  ", Set.of("7"), true)));
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> AuditReadGuard.subjectOf(null));
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> AuditReadGuard.scopeOf(new VerifiedCaller("reader-1", Set.of(), true)));
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> AuditReadGuard.scopeOf(new VerifiedCaller("reader-1", Set.of("7", "9"), true)));
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> AuditReadGuard.scopeOf(new VerifiedCaller("reader-1", Set.of("7"), false)));
  }

  @Test
  void superAdminBranchBindsOneChurch() {
    VerifiedCaller bound = AuditReadGuard.singleChurch("admin-1", "7");

    assertEquals("admin-1", bound.subject());
    assertEquals("7", AuditReadGuard.scopeOf(bound));
    assertEquals("7", ScopeResolver.requireScopeMatch(bound, "7"));
    assertThrows(ScopeResolver.ScopeDeniedException.class,
        () -> ScopeResolver.requireScopeMatch(bound, "9"));
  }

  @Test
  void superAdminWithoutGrantStaysUnverified() {
    VerifiedCaller raw = AuditReadGuard.unverified("admin-1");

    assertEquals("admin-1", AuditReadGuard.verifiedSubject(raw));
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> AuditReadGuard.scopeOf(raw));
  }

  @Test
  void eventUuidValidation() {
    String id = "123e4567-e89b-12d3-a456-426614174000";
    assertEquals(id, AuditReadGuard.eventUuid(id).toString());
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> AuditReadGuard.eventUuid(null));
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> AuditReadGuard.eventUuid("not-a-uuid"));
  }
}
