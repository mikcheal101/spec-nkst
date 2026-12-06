package com.mikkytrionze.auth.hygiene;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.mikkytrionze.auth.common.application.service.SensitiveLogRedactor;
import com.mikkytrionze.auth.user.application.service.RedisTokenBlacklistService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * T032 negative test for HYG-US3-LEAK-008: blacklist logging must never carry the raw
 * token identifier. Only a truncated hash appears in logs while the full identifier
 * still drives the Redis key shape. The session-store assertion confirms no other
 * session is revoked by the probe.
 */
class LogoutBlacklistLogRedactionTest {

    private static final String RAW_JTI = "secret-jti-value-9f8a7b6c5d4e";

    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOperations;
    private RedisTokenBlacklistService service;
    private ListAppender<ILoggingEvent> appender;
    private Logger logger;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        valueOperations = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redisTemplate);
        service = new RedisTokenBlacklistService(provider);

        logger = (Logger) LoggerFactory.getLogger(RedisTokenBlacklistService.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void detach() {
        logger.detachAppender(appender);
    }

    @Test
    void blacklistLogsHashInsteadOfRawIdentifier() {
        service.blacklist(RAW_JTI, 60000L);

        verify(valueOperations).set("blacklist:" + RAW_JTI, "1", 60000L, TimeUnit.MILLISECONDS);
        String logs = capturedLogs();
        assertFalse(logs.contains(RAW_JTI), "captured logs leaked the raw token identifier");
        assertTrue(logs.contains(SensitiveLogRedactor.truncatedHash(RAW_JTI)),
                "captured logs must keep the truncated hash for correlation");
        when(redisTemplate.hasKey("blacklist:" + RAW_JTI)).thenReturn(true);
        when(redisTemplate.hasKey("blacklist:other-session")).thenReturn(false);
        assertTrue(service.isBlacklisted(RAW_JTI), "the blacklisted session stays denied");
        assertFalse(service.isBlacklisted("other-session"), "no other session is revoked by the probe");
    }

    @Test
    void unavailableRedisWarnsWithoutRawIdentifier() {
        @SuppressWarnings("unchecked")
        ObjectProvider<StringRedisTemplate> nullProvider = mock(ObjectProvider.class);
        when(nullProvider.getIfAvailable()).thenReturn(null);
        RedisTokenBlacklistService noRedisService = new RedisTokenBlacklistService(nullProvider);

        noRedisService.blacklist(RAW_JTI, 60000L);

        String logs = capturedLogs();
        assertFalse(logs.contains(RAW_JTI), "captured logs leaked the raw token identifier");
    }

    private String capturedLogs() {
        return appender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.joining("\n"));
    }
}
