package com.mikkytrionze.announcement.security;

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
 * {@code true} and the caller denies the token. The one tolerated absence is a legacy
 * token with no {@code perm_epoch} claim at all: there is no epoch to compare, which is
 * a documented design decision in api-service's {@code AccessTokenGate}, not an
 * undeterminable state. This class mirrors api-service's service exactly so the two
 * edges cannot diverge.
 */
@Slf4j
@Service
public class TokenRevocationService {
    /** Redis key prefix for revoked token identifiers. */
    public static final String BLACKLIST_KEY_PREFIX = "blacklist:";
    /** Redis key prefix for per-user permission epochs. */
    public static final String PERM_EPOCH_KEY_PREFIX = "user:perm_epoch:";

    private final StringRedisTemplate redis;
    public TokenRevocationService(ObjectProvider<StringRedisTemplate> provider) { this.redis = provider.getIfAvailable(); }

    public boolean isBlacklisted(String jti) {
        if (jti == null || redis == null) return true;
        try {
            // null from Redis is undeterminable too: only an explicit FALSE allows.
            return !Boolean.FALSE.equals(redis.hasKey(BLACKLIST_KEY_PREFIX + jti));
        } catch (Exception e) {
            log.warn("Redis blacklist check failed; denying token: {}", e.getMessage());
            return true;
        }
    }

    public boolean isEpochStale(Long userId, Long tokenEpoch) {
        if (tokenEpoch == null) return false;
        if (userId == null || redis == null) return true;
        try {
            String v = redis.opsForValue().get(PERM_EPOCH_KEY_PREFIX + userId);
            if (v == null) return false;
            return tokenEpoch < Long.parseLong(v);
        } catch (Exception e) {
            log.warn("Redis epoch check failed; denying token: {}", e.getMessage());
            return true;
        }
    }
}
