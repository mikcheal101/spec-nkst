package com.mikkytrionze.announcement.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.authentication.TestingAuthenticationToken;

/**
 * T199 - closes the token revocation and permission evaluator branches: missing Redis,
 * null identifiers, epoch comparisons, malformed epochs, and every permission spelling.
 */
@ExtendWith(MockitoExtension.class)
class TokenRevocationBranchCoverageGapTest {

    @Mock private ObjectProvider<StringRedisTemplate> redisProvider;
    @Mock private StringRedisTemplate redis;
    @Mock private ValueOperations<String, String> operations;

    private TokenRevocationService serviceWith(StringRedisTemplate template) {
        when(redisProvider.getIfAvailable()).thenReturn(template);
        return new TokenRevocationService(redisProvider);
    }

    private static TestingAuthenticationToken token(String... roles) {
        return new TestingAuthenticationToken("alice", "pass", roles);
    }

    @Test
    void missingRedisFailsClosed() {
        TokenRevocationService service = serviceWith(null);

        assertThat(service.isBlacklisted("jti-1")).isTrue();
        assertThat(service.isEpochStale(9L, 3L)).isTrue();
        assertThat(service.isEpochStale(9L, null)).isFalse();
    }

    @Test
    void nullIdentifiersFailClosed() {
        TokenRevocationService service = serviceWith(redis);

        assertThat(service.isBlacklisted(null)).isTrue();
        assertThat(service.isEpochStale(null, 3L)).isTrue();
        assertThat(service.isEpochStale(9L, null)).isFalse();
    }

    @Test
    void blacklistReflectsRedis() {
        TokenRevocationService service = serviceWith(redis);
        when(redis.hasKey("blacklist:revoked")).thenReturn(true);
        when(redis.hasKey("blacklist:active")).thenReturn(false);

        assertThat(service.isBlacklisted("revoked")).isTrue();
        assertThat(service.isBlacklisted("active")).isFalse();
    }

    @Test
    void nullBlacklistLookupFailsClosed() {
        TokenRevocationService service = serviceWith(redis);
        when(redis.hasKey(anyString())).thenReturn(null);

        assertThat(service.isBlacklisted("any")).isTrue();
    }

    @Test
    void blacklistLookupFailureFailsClosed() {
        TokenRevocationService service = serviceWith(redis);
        when(redis.hasKey(anyString())).thenThrow(new RuntimeException("redis down"));

        assertThat(service.isBlacklisted("any")).isTrue();
    }

    @Test
    void epochComparisonUsesTheStoredEpoch() {
        TokenRevocationService service = serviceWith(redis);
        when(redis.opsForValue()).thenReturn(operations);
        when(operations.get("user:perm_epoch:9")).thenReturn("5");

        assertThat(service.isEpochStale(9L, 3L)).isTrue();
        assertThat(service.isEpochStale(9L, 5L)).isFalse();
        assertThat(service.isEpochStale(9L, 7L)).isFalse();
    }

    @Test
    void missingEpochRecordIsNotStale() {
        TokenRevocationService service = serviceWith(redis);
        when(redis.opsForValue()).thenReturn(operations);
        when(operations.get("user:perm_epoch:9")).thenReturn(null);

        assertThat(service.isEpochStale(9L, 1L)).isFalse();
    }

    @Test
    void unreadableEpochFailsClosed() {
        TokenRevocationService service = serviceWith(redis);
        when(redis.opsForValue()).thenThrow(new RuntimeException("redis down"));

        assertThat(service.isEpochStale(9L, 1L)).isTrue();
    }

    @Test
    void malformedStoredEpochFailsClosed() {
        TokenRevocationService service = serviceWith(redis);
        when(redis.opsForValue()).thenReturn(operations);
        when(operations.get("user:perm_epoch:9")).thenReturn("not-a-number");

        assertThat(service.isEpochStale(9L, 1L)).isTrue();
    }

    @Test
    void permissionEvaluatorMatchesEverySpelling() {
        PermissionEvaluatorService evaluator = new PermissionEvaluatorService();

        assertThat(evaluator.has(null, "CHURCH", "UPDATE")).isFalse();
        assertThat(evaluator.has(token("CHURCH:UPDATE"), "CHURCH", "UPDATE")).isTrue();
        assertThat(evaluator.has(token("CAN_UPDATE_CHURCH"), "CHURCH", "UPDATE")).isTrue();
        assertThat(evaluator.has(token("can_update_church"), "CHURCH", "UPDATE")).isTrue();
        assertThat(evaluator.has(token("ROLE_SUPER_ADMIN"), "CHURCH", "UPDATE")).isTrue();
        assertThat(evaluator.has(token("USER"), "CHURCH", "UPDATE")).isFalse();
    }
}
