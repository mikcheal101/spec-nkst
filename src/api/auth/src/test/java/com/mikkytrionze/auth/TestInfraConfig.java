package com.mikkytrionze.auth;

import org.mockito.Mockito;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.lenient;

@TestConfiguration
public class TestInfraConfig {
    // T140: stub Redis counters must reset between tests. The bean is a
    // singleton per Spring context, so a method-local map accumulates across
    // tests in the same JVM and trips per-principal/per-source budgets (429).
    public static final java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicLong> COUNTERS = new java.util.concurrent.ConcurrentHashMap<>();

    public static void reset() {
        COUNTERS.clear();
    }

    /**
     * T178 (019; Odin M1) — shared stub for the atomic increment-with-TTL Lua
     * script: one server round-trip per bucket that both counts and arms the
     * TTL, so no key can ever survive without one. The stub mirrors that
     * atomicity (single counter update per call). Tests simulating a store
     * outage override {@code execute} to throw and must re-apply this stub in
     * a finally block (see {@code RateLimitServiceIT}) so no other test in
     * the JVM observes the outage.
     */
    public static void stubAtomicIncrement(StringRedisTemplate template) {
        lenient().when(template.execute(any(RedisScript.class), anyList(), any())).thenAnswer(inv -> {
            java.util.List<String> keys = inv.getArgument(1);
            return COUNTERS.computeIfAbsent(keys.get(0),
                    k -> new java.util.concurrent.atomic.AtomicLong()).incrementAndGet();
        });
    }

    @Bean
    @Primary
    StringRedisTemplate stringRedisTemplate() {
        StringRedisTemplate template = Mockito.mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = Mockito.mock(ValueOperations.class);
        lenient().when(template.opsForValue()).thenReturn(ops);
        lenient().when(template.hasKey(anyString())).thenReturn(false);
        lenient().when(ops.get(anyString())).thenReturn(null);
        lenient().when(ops.increment(anyString())).thenAnswer(inv -> COUNTERS.computeIfAbsent(inv.getArgument(0), k -> new java.util.concurrent.atomic.AtomicLong()).incrementAndGet());
        lenient().when(template.expire(anyString(), any(java.time.Duration.class))).thenReturn(true);
        stubAtomicIncrement(template);
        return template;
    }

    @Bean
    @Primary
    org.springframework.kafka.core.KafkaTemplate<String, Object> kafkaTemplate() {
        return Mockito.mock(org.springframework.kafka.core.KafkaTemplate.class);
    }
}
