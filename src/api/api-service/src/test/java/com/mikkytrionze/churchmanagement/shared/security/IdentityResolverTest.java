package com.mikkytrionze.churchmanagement.shared.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import java.math.BigInteger;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The uid claim is immutable account identity: only an exact integral value that fits in a
 * long is usable. Truncating a fractional or overflowing number would resolve a different
 * account than the one the token names.
 */
class IdentityResolverTest {

    @Test
    void integralNumbersParse() {
        assertEquals(42L, IdentityResolver.parseUid(42L));
        assertEquals(42L, IdentityResolver.parseUid(42));
        assertEquals(42L, IdentityResolver.parseUid((short) 42));
        assertEquals(42L, IdentityResolver.parseUid((byte) 42));
        assertEquals(42L, IdentityResolver.parseUid(42.0d));
    }

    @Test
    void numericStringsParse() {
        assertEquals(42L, IdentityResolver.parseUid("42"));
        assertEquals(42L, IdentityResolver.parseUid(" 42 "));
    }

    @Test
    void fractionalNumbersAreRejectedInsteadOfTruncated() {
        assertNull(IdentityResolver.parseUid(42.9d));
        assertNull(IdentityResolver.parseUid(42.9f));
    }

    @Test
    void overflowingNumbersAreRejected() {
        assertNull(IdentityResolver.parseUid(BigInteger.valueOf(Long.MAX_VALUE).add(BigInteger.ONE)));
        assertNull(IdentityResolver.parseUid(1e20d));
        assertNull(IdentityResolver.parseUid("99999999999999999999"));
    }

    @Test
    void malformedAndNonNumericValuesAreRejected() {
        assertNull(IdentityResolver.parseUid(null));
        assertNull(IdentityResolver.parseUid("abc"));
        assertNull(IdentityResolver.parseUid("42.9"));
        assertNull(IdentityResolver.parseUid(" "));
        assertNull(IdentityResolver.parseUid(true));
        assertNull(IdentityResolver.parseUid(Double.NaN));
    }

    @Test
    void unusableUidInClaimsStillCountsAsPresent() {
        Map<String, Object> claims = Map.of(IdentityResolver.UID_CLAIM, 42.9d);

        assertEquals(true, IdentityResolver.hasUidClaim(claims));
        assertNull(IdentityResolver.uidFrom(claims));
    }

    @Test
    void resolveWithoutUidAndWithoutIdentifierNeverQueriesTheRepository() {
        MemberRepository repository = mock(MemberRepository.class);

        assertTrue(IdentityResolver.resolve(repository, Map.of(), null).isEmpty());
        verifyNoInteractions(repository);
    }
}
