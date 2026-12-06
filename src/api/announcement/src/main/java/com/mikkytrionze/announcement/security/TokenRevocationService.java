package com.mikkytrionze.announcement.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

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
        if (redis == null || jti == null) return false;
        try { return Boolean.TRUE.equals(redis.hasKey(BLACKLIST_KEY_PREFIX + jti)); } catch (Exception e) { return false; }
    }
    public boolean isEpochStale(Long userId, Long tokenEpoch) {
        if (redis == null || userId == null || tokenEpoch == null) return false;
        try { String v = redis.opsForValue().get(PERM_EPOCH_KEY_PREFIX + userId); return v != null && tokenEpoch < Long.parseLong(v); } catch (Exception e) { return false; }
    }
}
