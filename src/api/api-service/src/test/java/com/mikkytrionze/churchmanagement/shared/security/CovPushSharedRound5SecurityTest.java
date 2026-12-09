package com.mikkytrionze.churchmanagement.shared.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import com.mikkytrionze.churchmanagement.shared.security.SecurityStateReader.Presence;
import com.mikkytrionze.churchmanagement.shared.security.SecurityStateReader.ReadResult;

/**
 * T081 round-5: reachable misses across the small shared security files.
 *
 * <p>Covers {@link SecurityStateReader} presence helpers, null-operand sides,
 * blank credential state and foreign onboarding-missing items;
 * {@link PermissionEvaluatorService} null-grant filtering, lowercase legacy
 * grants and null-action church-admin denial; and {@link ScopeController}
 * null/unauthenticated callers.
 *
 * <p>Documented dead sides (proof, not forced): {@code read()} lines 94-95 —
 * {@code asStringList} only ever returns lists whose items are all in
 * {@code ONBOARDING_REQUIREMENTS}, so {@code !containsAll} can never be true
 * for a non-null result (any foreign item already yields null and is rejected
 * at the line 83 guard). Prior-lane finding carried forward: the
 * {@code !"ACTIVE"} disjunct is unreachable because only ACTIVE reaches that
 * comparison; it is documented here, not forced.
 */
class CovPushSharedRound5SecurityTest {

    private final SecurityStateReader reader = new SecurityStateReader();
    private final PermissionEvaluatorService evaluator = new PermissionEvaluatorService();

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private static Map<String, Object> validClaims() {
        Map<String, Object> claims = new HashMap<>();
        claims.put(SecurityStateReader.CLAIM_MUST_CHANGE_PASSWORD, Boolean.FALSE);
        claims.put(SecurityStateReader.CLAIM_ONBOARDING_REQUIRED, Boolean.FALSE);
        claims.put(SecurityStateReader.CLAIM_ONBOARDING_MISSING, List.of());
        claims.put(SecurityStateReader.CLAIM_CREDENTIAL_STATE, "ACTIVE");
        claims.put(SecurityStateReader.CLAIM_CREDENTIAL_EPOCH, 7L);
        claims.put(SecurityStateReader.CLAIM_SECURITY_STATE_VERSION, 1);
        return claims;
    }

    private static Map<String, Object> mutate(String claim, Object value) {
        Map<String, Object> claims = validClaims();
        claims.put(claim, value);
        return claims;
    }

    private void assertInvalid(Map<String, Object> claims) {
        ReadResult result = reader.read(claims);
        assertEquals(Presence.PRESENT, result.presence());
        assertNull(result.state());
        assertFalse(result.isValid());
    }

    private static Authentication authWith(GrantedAuthority... grants) {
        Authentication auth = mock(Authentication.class);
        when(auth.getAuthorities()).thenAnswer(inv -> List.of(grants));
        return auth;
    }

    @Test
    void presentAndAbsentPinsBothSides() {
        SecurityStateReader.SecurityState state =
                new SecurityStateReader.SecurityState(false, false, List.of(), "ACTIVE", 7L);

        assertTrue(new ReadResult(Presence.PRESENT, state).isPresent());
        assertFalse(new ReadResult(Presence.ABSENT, null).isPresent());
        assertTrue(new ReadResult(Presence.ABSENT, null).isAbsent());
        assertFalse(new ReadResult(Presence.PRESENT, state).isAbsent());
        assertTrue(new ReadResult(Presence.PRESENT, state).isValid());
        assertFalse(new ReadResult(Presence.PRESENT, null).isValid());
    }

    @Test
    void nullClaimsAreAbsent() {
        assertEquals(Presence.ABSENT, reader.read(null).presence());
        assertEquals(Presence.ABSENT, reader.read(Map.of()).presence());
    }

    @Test
    void validClaimsPass() {
        ReadResult result = reader.read(validClaims());

        assertTrue(result.isValid());
        assertNotNull(result.state());
        assertEquals("ACTIVE", result.state().credentialState());
        assertEquals(7L, result.state().credentialEpoch());
    }

    @Test
    void eachNullOperandDenies() {
        assertInvalid(mutate(SecurityStateReader.CLAIM_MUST_CHANGE_PASSWORD, "yes"));
        assertInvalid(mutate(SecurityStateReader.CLAIM_ONBOARDING_REQUIRED, 42));
        assertInvalid(mutate(SecurityStateReader.CLAIM_ONBOARDING_MISSING, "nope"));
        assertInvalid(mutate(SecurityStateReader.CLAIM_CREDENTIAL_STATE, 42));
        assertInvalid(mutate(SecurityStateReader.CLAIM_CREDENTIAL_EPOCH, "x"));
        assertInvalid(mutate(SecurityStateReader.CLAIM_SECURITY_STATE_VERSION, "x"));
    }

    @Test
    void blankCredentialStateDenies() {
        assertInvalid(mutate(SecurityStateReader.CLAIM_CREDENTIAL_STATE, "   "));
    }

    @Test
    void missingListRejectsBadItems() {
        Map<String, Object> foreign = validClaims();
        foreign.put(SecurityStateReader.CLAIM_ONBOARDING_MISSING, List.of("PASSWORD", "HACKER"));
        assertInvalid(foreign);

        Map<String, Object> typed = validClaims();
        typed.put(SecurityStateReader.CLAIM_ONBOARDING_MISSING, List.of(7));
        assertInvalid(typed);
    }

    @Test
    void variedGrantsResolve() {
        GrantedAuthority nullGrant = mock(GrantedAuthority.class);
        when(nullGrant.getAuthority()).thenReturn(null);

        assertTrue(evaluator.has(authWith(nullGrant, () -> "CHURCH:VIEW"), "church", "view"));
        assertTrue(evaluator.has(authWith(() -> "can_view_church"), "CHURCH", "VIEW"));
        assertTrue(evaluator.has(authWith(() -> "SUPER_ADMIN"), "ANYTHING", "DELETE"));
        assertFalse(evaluator.has(null, "CHURCH", "VIEW"));
    }

    @Test
    void churchAdminScopeGates() {
        Authentication admin = authWith(() -> "ROLE_CHURCH_ADMIN");

        assertFalse(evaluator.has(admin, "CHURCH", null));
        assertFalse(evaluator.has(admin, "CHURCH", "DELETE"));
        assertFalse(evaluator.has(admin, "MEMBERS", "VIEW"));
        assertTrue(evaluator.has(admin, "CHURCH", "VIEW"));
    }

    @Test
    void scopeControllerDeniesWithoutAuthentication() {
        SecurityUtils securityUtils = mock(SecurityUtils.class);
        ScopeController controller = new ScopeController(securityUtils);

        SecurityContextHolder.clearContext();
        ScopeController.ScopeResponse anonymous = controller.currentScopes();
        assertFalse(anonymous.unrestricted());
        assertTrue(anonymous.churchIds().isEmpty());

        Authentication unauthenticated = mock(Authentication.class);
        when(unauthenticated.isAuthenticated()).thenReturn(false);
        SecurityContextHolder.getContext().setAuthentication(unauthenticated);
        ScopeController.ScopeResponse denied = controller.currentScopes();
        assertFalse(denied.unrestricted());
        assertTrue(denied.churchIds().isEmpty());

        assertEquals(Set.of(), Set.copyOf(denied.churchIds()));
        verifyNoInteractions(securityUtils);
    }
}
