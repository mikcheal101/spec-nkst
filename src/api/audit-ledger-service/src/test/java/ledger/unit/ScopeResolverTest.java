package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import ledger.security.ScopeResolver;
import ledger.security.ScopeResolver.ScopeDeniedException;
import ledger.security.ScopeResolver.VerifiedCaller;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link ScopeResolver}. */
class ScopeResolverTest {

    @Test
    void singleChurchResolves() {
        VerifiedCaller caller = new VerifiedCaller("sub-1", Set.of("church-1"), true);
        assertEquals("church-1", ScopeResolver.resolveChurchScope(caller));
    }

    @Test
    void singleChurchWithWhitespaceResolvesTrimmed() {
        VerifiedCaller caller = new VerifiedCaller("sub-1", Set.of("  church-1  "), true);
        assertEquals("church-1", ScopeResolver.resolveChurchScope(caller));
    }

    @Test
    void nullCallerDenies() {
        assertThrows(ScopeDeniedException.class, () -> ScopeResolver.resolveChurchScope(null));
    }

    @Test
    void unverifiedDenies() {
        VerifiedCaller caller = new VerifiedCaller("sub-1", Set.of("church-1"), false);
        assertThrows(ScopeDeniedException.class, () -> ScopeResolver.resolveChurchScope(caller));
    }

    @Test
    void emptySetDenies() {
        VerifiedCaller caller = new VerifiedCaller("sub-1", Set.of(), true);
        assertThrows(ScopeDeniedException.class, () -> ScopeResolver.resolveChurchScope(caller));
    }

    @Test
    void nullSetDenies() {
        VerifiedCaller caller = new VerifiedCaller("sub-1", null, true);
        assertThrows(ScopeDeniedException.class, () -> ScopeResolver.resolveChurchScope(caller));
    }

    @Test
    void multiChurchDeniesAsAmbiguous() {
        VerifiedCaller caller = new VerifiedCaller("sub-1", Set.of("church-1", "church-2"), true);
        assertThrows(ScopeDeniedException.class, () -> ScopeResolver.resolveChurchScope(caller));
    }

    @Test
    void blankOnlyDenies() {
        VerifiedCaller caller = new VerifiedCaller("sub-1", Set.of("   ", "", "\t"), true);
        assertThrows(ScopeDeniedException.class, () -> ScopeResolver.resolveChurchScope(caller));
    }

    @Test
    void subtreeResolvesEveryVerifiedChurch() {
        VerifiedCaller caller =
            new VerifiedCaller("sub-1", Set.of(" 2 ", "church-1"), true);
        assertEquals(Set.of("2", "church-1"), ScopeResolver.resolveChurchSubtree(caller));
        assertEquals(Set.of("church-1"), ScopeResolver.resolveChurchSubtree(
            new VerifiedCaller("sub-1", Set.of("church-1"), true)));
    }

    @Test
    void subtreeDeniesMissingUnverifiedAndEmptyScope() {
        assertThrows(ScopeDeniedException.class,
            () -> ScopeResolver.resolveChurchSubtree(null));
        assertThrows(ScopeDeniedException.class, () -> ScopeResolver.resolveChurchSubtree(
            new VerifiedCaller("sub-1", Set.of("church-1"), false)));
        assertThrows(ScopeDeniedException.class,
            () -> ScopeResolver.resolveChurchSubtree(new VerifiedCaller("sub-1", Set.of(), true)));
        assertThrows(ScopeDeniedException.class, () -> ScopeResolver.resolveChurchSubtree(
            new VerifiedCaller("sub-1", Set.of("   ", ""), true)));
    }

    @Test
    void requireScopeMatchPassesOnEqual() {
        VerifiedCaller caller = new VerifiedCaller("sub-1", Set.of("church-1"), true);
        assertEquals("church-1", ScopeResolver.requireScopeMatch(caller, "church-1"));
    }

    @Test
    void requireScopeMatchMismatchDenies() {
        VerifiedCaller caller = new VerifiedCaller("sub-1", Set.of("church-1"), true);
        assertThrows(
                ScopeDeniedException.class,
                () -> ScopeResolver.requireScopeMatch(caller, "church-2"));
    }

    @Test
    void requireScopeMatchBlankRequestDenies() {
        VerifiedCaller caller = new VerifiedCaller("sub-1", Set.of("church-1"), true);
        assertThrows(
                ScopeDeniedException.class,
                () -> ScopeResolver.requireScopeMatch(caller, "   "));
    }

    @Test
    void requireScopeMatchNullRequestDenies() {
        VerifiedCaller caller = new VerifiedCaller("sub-1", Set.of("church-1"), true);
        assertThrows(
                ScopeDeniedException.class, () -> ScopeResolver.requireScopeMatch(caller, null));
    }

    @Test
    void requireScopeMatchNullCallerDenies() {
        assertThrows(
                ScopeDeniedException.class, () -> ScopeResolver.requireScopeMatch(null, "church-1"));
    }

    @Test
    void denialCarriesFixedMessageAnd403() {
        ScopeDeniedException denied = assertThrows(
                ScopeDeniedException.class,
                () -> ScopeResolver.resolveChurchScope(null));
        assertEquals("access denied: unresolved church scope", denied.getMessage());
        assertEquals(403, denied.statusCode());
    }

    @Test
    void verifiedCallerDefensiveCopy() {
        Set<String> input = new HashSet<>(Set.of("church-1"));
        VerifiedCaller caller = new VerifiedCaller("sub-1", input, true);
        input.add("church-2");
        input.clear();
        assertEquals(Set.of("church-1"), caller.churchIds());
        assertTrue(ScopeResolver.resolveChurchScope(caller).equals("church-1"));
    }

    @Test
    void verifiedCallerChurchIdsImmutable() {
        VerifiedCaller caller = new VerifiedCaller("sub-1", Set.of("church-1"), true);
        assertThrows(
                UnsupportedOperationException.class,
                () -> caller.churchIds().add("church-2"));
    }
}
