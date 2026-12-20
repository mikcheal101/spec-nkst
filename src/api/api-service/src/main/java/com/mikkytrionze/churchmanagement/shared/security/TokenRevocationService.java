package com.mikkytrionze.churchmanagement.shared.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Redis-backed revocation checks for bearer access tokens.
 *
 * <p>Both checks answer the "deny" question, so they fail closed: when the revocation
 * state cannot be determined (Redis absent, unreachable, or answering garbage; a token
 * with no {@code jti}; an epoch claim with no user to compare it against) they return
 * {@code true} and the caller denies the token.
 *
 * <p>Two absences are tolerated and allow the token instead:
 * <ul>
 *   <li>a legacy token with no {@code perm_epoch} claim at all: there is no epoch to
 *       compare, a documented design decision in {@link AccessTokenGate};</li>
 *   <li>a present epoch whose {@code user:perm_epoch:<uid>} key is missing from Redis:
 *       a missing key is indistinguishable from an evicted key, a flushed database, or
 *       a cutoff write that was swallowed, so a revoked token can pass until the key is
 *       repopulated. This is a documented residual, not proof that no revocation
 *       happened; closing it requires a database fallback for the epoch.
 * </ul>
 */
@Slf4j
@Service
public class TokenRevocationService {
    private final StringRedisTemplate redis;
    public TokenRevocationService(ObjectProvider<StringRedisTemplate> provider) { this.redis = provider.getIfAvailable(); }

    public boolean isBlacklisted(String jti) {
        if (jti == null || redis == null) return true;
        try {
            // null from Redis is undeterminable too: only an explicit FALSE allows.
            return !Boolean.FALSE.equals(redis.hasKey("blacklist:" + jti));
        } catch (Exception e) {
            log.warn("Redis blacklist check failed; denying token: {}", e.getMessage());
            return true;
        }
    }

    public boolean isEpochStale(Long userId, Long tokenEpoch) {
        if (tokenEpoch == null) return false;
        if (userId == null || redis == null) return true;
        try {
            String v = redis.opsForValue().get("user:perm_epoch:" + userId);
            if (v == null) return false;
            long current = Long.parseLong(v);
            return tokenEpoch < current;
        } catch (Exception e) {
            log.warn("Redis epoch check failed; denying token: {}", e.getMessage());
            return true;
        }
    }
}
