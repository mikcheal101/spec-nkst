package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.common.application.service.SensitiveLogRedactor;
import com.mikkytrionze.auth.common.infrastructure.redis.RedisKeyNamespaces;
import com.mikkytrionze.auth.user.domain.service.TokenBlacklistService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class RedisTokenBlacklistService implements TokenBlacklistService {

    private final StringRedisTemplate redisTemplate;

    public RedisTokenBlacklistService(ObjectProvider<StringRedisTemplate> redisTemplateProvider) {
        this.redisTemplate = redisTemplateProvider.getIfAvailable();
        if (this.redisTemplate == null) {
            log.warn("Redis not available — token blacklisting is disabled");
        }
    }

    @Override
    public void blacklist(String jti, long ttlMillis) {
        if (redisTemplate == null) {
            // The identifier itself never reaches the log: only its truncated hash does.
            log.warn("Cannot blacklist token hash {} — Redis unavailable", SensitiveLogRedactor.truncatedHash(jti));
            return;
        }
        String key = RedisKeyNamespaces.BLACKLIST_PREFIX + jti;
        redisTemplate.opsForValue().set(key, "1", ttlMillis, TimeUnit.MILLISECONDS);
        log.info("Token hash blacklisted: {}", SensitiveLogRedactor.truncatedHash(jti));
    }

    @Override
    public boolean isBlacklisted(String jti) {
        if (redisTemplate == null) {
            return false;
        }
        String key = RedisKeyNamespaces.BLACKLIST_PREFIX + jti;
        return Boolean.TRUE.equals(redisTemplate.hasKey(key));
    }
}
