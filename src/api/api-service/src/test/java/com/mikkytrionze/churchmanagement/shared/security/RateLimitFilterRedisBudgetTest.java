package com.mikkytrionze.churchmanagement.shared.security;

import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Round-7 hardening of the fail-open rate limiter.
 *
 * <p>Two guarantees are pinned here. First, the short Redis budget bounds the whole
 * rate-limit operation, not one command: a hanging Redis must release the request
 * thread instead of stacking the INCR and the EXPIRE (and every later request behind
 * them). Second, a counter key can never outlive its window without a TTL: a failed
 * EXPIRE deletes the key, and an over-budget request retries arming the TTL, so no
 * actor is ever locked out of a URI permanently.
 */
class RateLimitFilterRedisBudgetTest {

    private static final String PATH = "/api/v1/members";

    private static RateLimitFilter filter(StringRedisTemplate redis) {
        @SuppressWarnings("unchecked")
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redis);
        return new RateLimitFilter(provider, 120, 600);
    }

    private static StringRedisTemplate redisWithIncrement(Answer<Long> increment) {
        StringRedisTemplate template = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(template.opsForValue()).thenReturn(ops);
        when(ops.increment(anyString())).thenAnswer(increment);
        return template;
    }

    private static MockHttpServletResponse run(RateLimitFilter filter) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", PATH);
        request.setRemoteAddr("10.0.0.9");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    @Test
    void wholeRedisOperationIsCutAtTheShortBudgetAndFailsOpen() throws Exception {
        StringRedisTemplate template = redisWithIncrement(invocation -> {
            Thread.sleep(5000);
            return 1L;
        });

        long startedAt = System.nanoTime();
        MockHttpServletResponse response = run(filter(template));
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);

        assertEquals(200, response.getStatus());
        assertTrue(elapsedMs < 2000,
                () -> "request waited " + elapsedMs + "ms on a hanging Redis command; the fail-open budget must release it");
    }

    @Test
    void expireFailureDeletesTheCounterKeyInsteadOfLeavingItWithoutTtl() throws Exception {
        StringRedisTemplate template = redisWithIncrement(invocation -> 1L);
        doThrow(new RuntimeException("expire timed out")).when(template).expire(anyString(), any(Duration.class));

        assertEquals(200, run(filter(template)).getStatus());

        verify(template).delete(anyString());
    }

    @Test
    void expireAndDeleteFailureStillFailsOpen() throws Exception {
        StringRedisTemplate template = redisWithIncrement(invocation -> 1L);
        doThrow(new RuntimeException("expire timed out")).when(template).expire(anyString(), any(Duration.class));
        doThrow(new RuntimeException("delete timed out")).when(template).delete(anyString());

        assertEquals(200, run(filter(template)).getStatus());
    }

    @Test
    void overBudgetRequestRearmsTheTtlSoNoLockoutCanBePermanent() throws Exception {
        StringRedisTemplate template = redisWithIncrement(invocation -> 121L);

        assertEquals(429, run(filter(template)).getStatus());

        verify(template).expire(anyString(), eq(Duration.ofSeconds(60)));
    }

    @Test
    void rejectedTaskDuringShutdownFailsOpen() throws Exception {
        RateLimitFilter filter = filter(redisWithIncrement(invocation -> 1L));
        filter.shutdownRedisOps();

        assertEquals(200, run(filter).getStatus());
    }

    @Test
    void interruptedBudgetWaitFailsOpenAndPreservesTheInterrupt() throws Exception {
        StringRedisTemplate template = redisWithIncrement(invocation -> {
            Thread.sleep(2000);
            return 1L;
        });

        Thread.currentThread().interrupt();
        try {
            assertEquals(200, run(filter(template)).getStatus());
            assertTrue(Thread.currentThread().isInterrupted(),
                    "the interrupt flag must be preserved for the caller");
        } finally {
            Thread.interrupted();
        }
    }
}
