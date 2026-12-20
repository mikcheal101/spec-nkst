package com.mikkytrionze.churchmanagement.shared.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Pins the fail-closed contract of the token-revocation checks: when the revocation
 * state (blacklist membership or permission epoch) cannot be determined, the answer is
 * "deny" (true), never "allow" (false). Two absences are tolerated: a legacy token with
 * no {@code perm_epoch} claim, and a present epoch whose Redis key is missing (the
 * documented residual - a missing key looks the same as an evicted one).
 */
class TokenRevocationServiceTest {

    private static TokenRevocationService serviceWith(StringRedisTemplate redis) {
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redis);
        return new TokenRevocationService(provider);
    }

    @Test
    void isBlacklisted_returnsTrueWhenRedisHasKey() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.hasKey("blacklist:jti-1")).thenReturn(true);

        assertTrue(serviceWith(redis).isBlacklisted("jti-1"));
    }

    @Test
    void isBlacklisted_returnsFalseWhenKeyIsAbsent() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.hasKey("blacklist:jti-1")).thenReturn(false);

        assertFalse(serviceWith(redis).isBlacklisted("jti-1"));
    }

    @Test
    void isBlacklisted_deniesWhenRedisIsUnavailable() {
        assertTrue(serviceWith(null).isBlacklisted("jti-1"));
    }

    @Test
    void isBlacklisted_deniesWhenRedisThrows() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.hasKey("blacklist:jti-1")).thenThrow(new RuntimeException("redis down"));

        assertTrue(serviceWith(redis).isBlacklisted("jti-1"));
    }

    @Test
    void isBlacklisted_deniesWhenJtiIsMissing() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);

        assertTrue(serviceWith(redis).isBlacklisted(null));
        verifyNoInteractions(redis);
    }

    @Test
    void isEpochStale_returnsTrueWhenTokenEpochOlderThanCurrent() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.get("user:perm_epoch:7")).thenReturn("3");

        assertTrue(serviceWith(redis).isEpochStale(7L, 2L));
    }

    @Test
    void isEpochStale_returnsFalseWhenTokenEpochCurrent() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.get("user:perm_epoch:7")).thenReturn("2");

        assertFalse(serviceWith(redis).isEpochStale(7L, 2L));
    }

    @Test
    void isEpochStale_deniesWhenRedisIsUnavailable() {
        assertTrue(serviceWith(null).isEpochStale(7L, 2L));
    }

    @Test
    void isEpochStale_deniesOnRedisFailure() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenThrow(new RuntimeException("redis down"));

        assertTrue(serviceWith(redis).isEpochStale(7L, 2L));
    }

    @Test
    void isEpochStale_deniesWhenStoredEpochIsMalformed() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.get("user:perm_epoch:7")).thenReturn("not-a-number");

        assertTrue(serviceWith(redis).isEpochStale(7L, 2L));
    }

    @Test
    void isEpochStale_deniesWhenUserIsMissingButEpochIsPresent() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);

        assertTrue(serviceWith(redis).isEpochStale(null, 2L));
        verifyNoInteractions(redis);
    }

    @Test
    void isEpochStale_toleratesLegacyTokenWithoutEpochClaim() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);

        // AccessTokenGate keeps legacy tokens (no perm_epoch claim) admissible; with no
        // epoch there is nothing to compare, so this is not an undeterminable state.
        assertFalse(serviceWith(redis).isEpochStale(7L, null));
        assertFalse(serviceWith(null).isEpochStale(7L, null));
        verifyNoInteractions(redis);
    }

    @Test
    void isEpochStale_toleratesWhenNoEpochIsRecorded() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.get("user:perm_epoch:7")).thenReturn(null);

        // A missing key is tolerated, but Redis cannot distinguish "no epoch was ever
        // written" from an evicted key or a swallowed cutoff write. Documented residual:
        // without a database fallback this check cannot deny here.
        assertFalse(serviceWith(redis).isEpochStale(7L, 2L));
    }
}
