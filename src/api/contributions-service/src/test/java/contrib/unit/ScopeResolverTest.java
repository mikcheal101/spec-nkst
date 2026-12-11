package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import contrib.security.ScopeResolver;
import contrib.security.ScopeResolver.ScopeDeniedException;
import contrib.security.ScopeResolver.VerifiedCaller;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

// Church scope resolution is fail-closed: a missing, ambiguous, unverified
// or mismatched scope always denies with a fixed 403 message that carries
// no identity data. Pure unit test, no Spring, no I/O.
class ScopeResolverTest {

  private static VerifiedCaller caller(boolean verified, String... churches) {
    return new VerifiedCaller("subject-1", Set.of(churches), verified);
  }

  @Test
  void verifiedCaller_copiesChurchIds_andToleratesNull() {
    HashSet<String> raw = new HashSet<>(Set.of("ch_001"));

    VerifiedCaller caller = new VerifiedCaller("subject-1", raw, true);
    raw.add("ch_999");

    assertEquals(Set.of("ch_001"), caller.churchIds());
    assertEquals(Set.of(), new VerifiedCaller("subject-1", null, true).churchIds());
    assertThrows(UnsupportedOperationException.class,
        () -> caller.churchIds().add("ch_002"));
  }

  @Test
  void singleVerifiedChurch_resolves() {
    assertEquals("ch_001", ScopeResolver.resolveChurchScope(caller(true, "ch_001")));
  }

  @Test
  void duplicatedChurchAfterTrim_resolvesToSingleScope() {
    assertEquals("ch_001",
        ScopeResolver.resolveChurchScope(caller(true, " ch_001 ", "ch_001")));
  }

  @Test
  void nullCaller_denies() {
    assertThrows(ScopeDeniedException.class, () -> ScopeResolver.resolveChurchScope(null));
  }

  @Test
  void unverifiedCaller_denies() {
    assertThrows(ScopeDeniedException.class,
        () -> ScopeResolver.resolveChurchScope(caller(false, "ch_001")));
  }

  @Test
  void missingChurch_denies() {
    assertThrows(ScopeDeniedException.class,
        () -> ScopeResolver.resolveChurchScope(caller(true)));
    assertThrows(ScopeDeniedException.class,
        () -> ScopeResolver.resolveChurchScope(caller(true, " ", "")));
  }

  @Test
  void ambiguousChurches_deny() {
    assertThrows(ScopeDeniedException.class,
        () -> ScopeResolver.resolveChurchScope(caller(true, "ch_001", "ch_002")));
  }

  @Test
  void matchingScope_returnsScope() {
    assertEquals("ch_001",
        ScopeResolver.requireScopeMatch(caller(true, "ch_001"), "ch_001"));
    assertEquals("ch_001",
        ScopeResolver.requireScopeMatch(caller(true, "ch_001"), " ch_001 "));
  }

  @Test
  void blankRequestedChurch_denies() {
    VerifiedCaller caller = caller(true, "ch_001");

    assertThrows(ScopeDeniedException.class,
        () -> ScopeResolver.requireScopeMatch(caller, null));
    assertThrows(ScopeDeniedException.class,
        () -> ScopeResolver.requireScopeMatch(caller, ""));
    assertThrows(ScopeDeniedException.class,
        () -> ScopeResolver.requireScopeMatch(caller, "   "));
  }

  @Test
  void mismatchedChurch_denies() {
    assertThrows(ScopeDeniedException.class,
        () -> ScopeResolver.requireScopeMatch(caller(true, "ch_001"), "ch_002"));
  }

  @Test
  void denialCarriesFixed403MessageWithoutSecrets() {
    ScopeDeniedException denial = assertThrows(ScopeDeniedException.class,
        () -> ScopeResolver.resolveChurchScope(null));

    assertEquals(403, denial.statusCode());
    assertEquals("access denied: unresolved church scope", denial.getMessage());
    String message = denial.getMessage().toLowerCase();
    assertFalse(message.contains("subject"));
    assertFalse(message.contains("ch_001"));
    assertFalse(message.contains("token"));
    assertFalse(message.contains("secret"));
  }
}
