package com.mikkytrionze.churchmanagement.shared.security;

import com.mikkytrionze.churchmanagement.shared.security.SecurityStateReader.Presence;
import com.mikkytrionze.churchmanagement.shared.security.SecurityStateReader.ReadResult;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T131. The reader distinguishes absent legacy claims from present-but-invalid claims and never
 * invents a permissive default for any missing, malformed, or unsupported value.
 */
class SecurityStateReaderTest {

    private final SecurityStateReader reader = new SecurityStateReader();

    private Map<String, Object> validClaims() {
        Map<String, Object> claims = new HashMap<>();
        claims.put(SecurityStateReader.CLAIM_MUST_CHANGE_PASSWORD, false);
        claims.put(SecurityStateReader.CLAIM_ONBOARDING_REQUIRED, false);
        claims.put(SecurityStateReader.CLAIM_ONBOARDING_MISSING, List.of());
        claims.put(SecurityStateReader.CLAIM_CREDENTIAL_STATE, "ACTIVE");
        claims.put(SecurityStateReader.CLAIM_CREDENTIAL_EPOCH, 0L);
        claims.put(SecurityStateReader.CLAIM_SECURITY_STATE_VERSION, 1);
        return claims;
    }

    @Test
    void nullOrClaimlessTokensAreTreatedAsAbsent() {
        assertTrue(reader.read(null).isAbsent());
        assertTrue(reader.read(Map.of("uid", 1L, "authorities", List.of())).isAbsent());
        assertNull(reader.read(null).state());
    }

    @Test
    void aTokenWithOnlySomeSecurityClaimsIsPresentButInvalid() {
        Map<String, Object> claims = validClaims();
        claims.remove(SecurityStateReader.CLAIM_CREDENTIAL_EPOCH);

        ReadResult result = reader.read(claims);

        assertEquals(Presence.PRESENT, result.presence());
        assertFalse(result.isValid());
        assertNull(result.state());
    }

    @Test
    void aCompleteCanonicalClaimSetIsValid() {
        ReadResult result = reader.read(validClaims());

        assertTrue(result.isValid());
        assertEquals(false, result.state().mustChangePassword());
        assertEquals(false, result.state().onboardingRequired());
        assertEquals(List.of(), result.state().onboardingMissing());
        assertEquals("ACTIVE", result.state().credentialState());
        assertEquals(0L, result.state().credentialEpoch());
    }

    @Test
    void gatedAndMissingRequirementsArePreserved() {
        Map<String, Object> claims = validClaims();
        claims.put(SecurityStateReader.CLAIM_MUST_CHANGE_PASSWORD, true);
        claims.put(SecurityStateReader.CLAIM_ONBOARDING_REQUIRED, true);
        claims.put(SecurityStateReader.CLAIM_ONBOARDING_MISSING, List.of("PASSWORD", "PROFILE"));
        claims.put(SecurityStateReader.CLAIM_CREDENTIAL_STATE, "temporary");

        ReadResult result = reader.read(claims);

        assertTrue(result.isValid());
        assertTrue(result.state().mustChangePassword());
        assertTrue(result.state().onboardingRequired());
        assertEquals(List.of("PASSWORD", "PROFILE"), result.state().onboardingMissing());
        assertEquals("TEMPORARY", result.state().credentialState());
    }

    @Test
    void nonBooleanGatesAreInvalid() {
        Map<String, Object> claims = validClaims();
        claims.put(SecurityStateReader.CLAIM_MUST_CHANGE_PASSWORD, "false");

        assertInvalid(claims);
    }

    @Test
    void aNonListMissingRequirementIsInvalid() {
        Map<String, Object> claims = validClaims();
        claims.put(SecurityStateReader.CLAIM_ONBOARDING_MISSING, "PASSWORD");

        assertInvalid(claims);
    }

    @Test
    void anUnknownMissingRequirementIsInvalid() {
        Map<String, Object> claims = validClaims();
        claims.put(SecurityStateReader.CLAIM_ONBOARDING_MISSING, List.of("CHURCH"));

        assertInvalid(claims);
    }

    @Test
    void aBlankCredentialStateIsInvalid() {
        Map<String, Object> claims = validClaims();
        claims.put(SecurityStateReader.CLAIM_CREDENTIAL_STATE, "   ");

        assertInvalid(claims);
    }

    @Test
    void anUnknownCredentialStateIsInvalid() {
        Map<String, Object> claims = validClaims();
        claims.put(SecurityStateReader.CLAIM_CREDENTIAL_STATE, "PENDING");

        assertInvalid(claims);
    }

    @Test
    void aNonNumericEpochIsInvalid() {
        Map<String, Object> claims = validClaims();
        claims.put(SecurityStateReader.CLAIM_CREDENTIAL_EPOCH, "zero");

        assertInvalid(claims);
    }

    @Test
    void anUnsupportedSchemaVersionIsInvalid() {
        Map<String, Object> claims = validClaims();
        claims.put(SecurityStateReader.CLAIM_SECURITY_STATE_VERSION, 2);

        assertInvalid(claims);
    }

    @Test
    void anExpiredCredentialStateIsStillAValidKnownState() {
        Map<String, Object> claims = validClaims();
        claims.put(SecurityStateReader.CLAIM_CREDENTIAL_STATE, "EXPIRED");
        claims.put(SecurityStateReader.CLAIM_MUST_CHANGE_PASSWORD, true);

        ReadResult result = reader.read(claims);

        assertTrue(result.isValid());
        assertEquals("EXPIRED", result.state().credentialState());
    }

    private void assertInvalid(Map<String, Object> claims) {
        ReadResult result = reader.read(claims);
        assertEquals(Presence.PRESENT, result.presence());
        assertFalse(result.isValid());
        assertNull(result.state());
    }
}
