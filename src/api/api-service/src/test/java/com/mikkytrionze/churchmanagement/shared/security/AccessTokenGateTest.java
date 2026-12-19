package com.mikkytrionze.churchmanagement.shared.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.shared.security.AccessTokenGate.Denial;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The gate is the single admission rule shared by the HTTP edge and the internal gRPC edge:
 * every check (revocation, type, uid, permission epoch, security state) denies on its own.
 */
class AccessTokenGateTest {

    private TokenRevocationService revocationService;
    private AccessTokenGate gate;

    @BeforeEach
    void setUp() {
        revocationService = mock(TokenRevocationService.class);
        gate = new AccessTokenGate(revocationService, new SecurityStateReader());
    }

    private Map<String, Object> validClaims() {
        Map<String, Object> claims = new HashMap<>();
        claims.put("type", "access");
        claims.put("uid", 1L);
        claims.put("perm_epoch", 2L);
        claims.put(SecurityStateReader.CLAIM_MUST_CHANGE_PASSWORD, false);
        claims.put(SecurityStateReader.CLAIM_ONBOARDING_REQUIRED, false);
        claims.put(SecurityStateReader.CLAIM_ONBOARDING_MISSING, List.of());
        claims.put(SecurityStateReader.CLAIM_CREDENTIAL_STATE, "ACTIVE");
        claims.put(SecurityStateReader.CLAIM_CREDENTIAL_EPOCH, 0L);
        claims.put(SecurityStateReader.CLAIM_SECURITY_STATE_VERSION, 1);
        return claims;
    }

    @Test
    void allowsAnAccessTokenThatPassesEveryGate() {
        assertNull(gate.evaluate(validClaims(), "jti-1"));

        verify(revocationService).isBlacklisted("jti-1");
        verify(revocationService).isEpochStale(1L, 2L);
    }

    @Test
    void deniesARevokedToken() {
        when(revocationService.isBlacklisted("jti-1")).thenReturn(true);

        assertEquals(Denial.REVOKED, gate.evaluate(validClaims(), "jti-1"));

        verify(revocationService, never()).isEpochStale(any(), any());
    }

    @Test
    void deniesARefreshTokenEvenWhenItCarriesUidAndSecurityState() {
        Map<String, Object> claims = validClaims();
        claims.put("type", "refresh");

        assertEquals(Denial.STALE, gate.evaluate(claims, "jti-1"));

        verify(revocationService, never()).isEpochStale(any(), any());
    }

    @Test
    void deniesATokenWithoutATypeClaim() {
        Map<String, Object> claims = validClaims();
        claims.remove("type");

        assertEquals(Denial.STALE, gate.evaluate(claims, "jti-1"));
    }

    @Test
    void deniesANonStringTypeClaim() {
        Map<String, Object> claims = validClaims();
        claims.put("type", 1);

        assertEquals(Denial.STALE, gate.evaluate(claims, "jti-1"));
    }

    @Test
    void deniesAPresentButUnusableUid() {
        Map<String, Object> claims = validClaims();
        claims.put("uid", "not-a-number");

        assertEquals(Denial.STALE, gate.evaluate(claims, "jti-1"));

        verify(revocationService, never()).isEpochStale(any(), any());
    }

    @Test
    void deniesAPresentButUnparseablePermissionEpoch() {
        Map<String, Object> claims = validClaims();
        claims.put("perm_epoch", "not-a-number");

        assertEquals(Denial.STALE, gate.evaluate(claims, "jti-1"));

        verify(revocationService, never()).isEpochStale(any(), any());
    }

    @Test
    void deniesAFractionalPermissionEpoch() {
        Map<String, Object> claims = validClaims();
        claims.put("perm_epoch", 2.9d);

        assertEquals(Denial.STALE, gate.evaluate(claims, "jti-1"));

        verify(revocationService, never()).isEpochStale(any(), any());
    }

    @Test
    void toleratesAMissingPermissionEpochForLegacyTokens() {
        Map<String, Object> claims = validClaims();
        claims.remove("perm_epoch");

        assertNull(gate.evaluate(claims, "jti-1"));

        verify(revocationService).isEpochStale(1L, null);
    }

    @Test
    void deniesAStalePermissionEpoch() {
        when(revocationService.isEpochStale(1L, 2L)).thenReturn(true);

        assertEquals(Denial.STALE, gate.evaluate(validClaims(), "jti-1"));
    }

    @Test
    void deniesAnExpiredCredential() {
        Map<String, Object> claims = validClaims();
        claims.put(SecurityStateReader.CLAIM_CREDENTIAL_STATE, "EXPIRED");

        assertEquals(Denial.NOT_ELIGIBLE, gate.evaluate(claims, "jti-1"));
    }

    @Test
    void deniesAMustChangePasswordToken() {
        Map<String, Object> claims = validClaims();
        claims.put(SecurityStateReader.CLAIM_MUST_CHANGE_PASSWORD, true);

        assertEquals(Denial.ROTATION_REQUIRED, gate.evaluate(claims, "jti-1"));
    }

    @Test
    void deniesATemporaryCredential() {
        Map<String, Object> claims = validClaims();
        claims.put(SecurityStateReader.CLAIM_CREDENTIAL_STATE, "TEMPORARY");

        assertEquals(Denial.ROTATION_REQUIRED, gate.evaluate(claims, "jti-1"));
    }

    @Test
    void deniesOnboardingRequired() {
        Map<String, Object> claims = validClaims();
        claims.put(SecurityStateReader.CLAIM_ONBOARDING_REQUIRED, true);

        assertEquals(Denial.SECURITY_STATE_REQUIRED, gate.evaluate(claims, "jti-1"));
    }

    @Test
    void deniesOnboardingMissingRequirements() {
        Map<String, Object> claims = validClaims();
        claims.put(SecurityStateReader.CLAIM_ONBOARDING_MISSING, List.of("PASSWORD"));

        assertEquals(Denial.SECURITY_STATE_REQUIRED, gate.evaluate(claims, "jti-1"));
    }

    @Test
    void deniesAbsentSecurityStateClaims() {
        Map<String, Object> claims = validClaims();
        claims.keySet().removeIf(key -> key.startsWith("onboarding")
                || key.startsWith("must_change") || key.startsWith("cred_") || key.startsWith("sec_state"));

        assertEquals(Denial.STALE, gate.evaluate(claims, "jti-1"));
    }

    @Test
    void deniesMalformedSecurityStateClaims() {
        Map<String, Object> claims = validClaims();
        claims.put(SecurityStateReader.CLAIM_CREDENTIAL_STATE, "UNKNOWN");

        assertEquals(Denial.STALE, gate.evaluate(claims, "jti-1"));
    }

    @Test
    void nullClaimsDeny() {
        assertEquals(Denial.STALE, gate.evaluate(null, "jti-1"));
    }
}
