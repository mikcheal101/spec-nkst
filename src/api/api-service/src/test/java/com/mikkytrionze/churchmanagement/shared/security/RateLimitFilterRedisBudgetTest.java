package com.mikkytrionze.churchmanagement.shared.security;

import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.connection.ExpirationOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.types.Expiration;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Round-8 hardening of the fail-open rate limiter.
 *
 * <p>Three guarantees are pinned here. First, the short Redis budget releases the request
 * thread and cancels the hanging task instead of waiting for it. Second, a failed EXPIRE
 * never deletes the counter key: it cannot drop the TTL a concurrent request just armed, and
 * a key that lost its TTL is healed by the next request (EXPIRE NX). Third, the shutdown and
 * interruption paths are asserted by mechanism (rejection, cancellation), not just by the
 * final 200, so the guards cannot be deleted while the tests stay green.
 */
class RateLimitFilterRedisBudgetTest {

    private static final String PATH = "/api/v1/members";

    private static RateLimitFilter filter(StringRedisTemplate redis) {
        return filter(redis, 120);
    }

    private static RateLimitFilter filter(StringRedisTemplate redis, int budget) {
        @SuppressWarnings("unchecked")
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redis);
        return new RateLimitFilter(provider, budget, 600);
    }

    private static StringRedisTemplate redisWithIncrement(Answer<Long> increment) {
        StringRedisTemplate template = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(template.opsForValue()).thenReturn(ops);
        when(ops.increment(anyString())).thenAnswer(increment);
        return template;
    }

    private static ValueOperations<String, String> valueOps(StringRedisTemplate template) {
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(template.opsForValue()).thenReturn(ops);
        return ops;
    }

    private static MockHttpServletResponse run(RateLimitFilter filter) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", PATH);
        request.setRemoteAddr("10.0.0.9");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    @Test
    void theShortBudgetReleasesTheRequestAndCancelsTheHangingTask() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch cancelled = new CountDownLatch(1);
        StringRedisTemplate template = redisWithIncrement(invocation -> {
            started.countDown();
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException interrupted) {
                cancelled.countDown();
            }
            return 1L;
        });

        assertEquals(200, run(filter(template)).getStatus());

        assertTrue(started.await(2, TimeUnit.SECONDS), "the limiter task must have run");
        assertTrue(cancelled.await(5, TimeUnit.SECONDS),
                "a timed-out limiter task must be cancelled instead of blocking the request thread");
    }

    @Test
    void failedExpireNeverDeletesTheTtlAnotherRequestJustArmed() throws Exception {
        AtomicLong counter = new AtomicLong();
        AtomicLong ttlSeconds = new AtomicLong(-1);
        CountDownLatch firstExpireEntered = new CountDownLatch(1);
        CountDownLatch secondExpireDone = new CountDownLatch(1);
        StringRedisTemplate template = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = valueOps(template);
        when(ops.increment(anyString())).thenAnswer(invocation -> counter.incrementAndGet());
        doAnswer(invocation -> {
            if (counter.get() == 1L) {
                firstExpireEntered.countDown();
                if (!secondExpireDone.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("the second request never armed the TTL");
                }
                throw new RuntimeException("expire timed out");
            }
            ttlSeconds.set(60);
            secondExpireDone.countDown();
            return true;
        }).when(template).expire(anyString(), any(Duration.class));
        doAnswer(invocation -> {
            counter.set(0);
            ttlSeconds.set(-1);
            return true;
        }).when(template).delete(anyString());

        RateLimitFilter filter = filter(template, 1);
        Thread firstRequest = new Thread(() -> {
            try {
                run(filter);
            } catch (Exception ignored) {
                // fail-open answers 200; nothing to propagate
            }
        });
        firstRequest.start();
        assertTrue(firstExpireEntered.await(5, TimeUnit.SECONDS));
        run(filter); // second request: 2 > budget, its EXPIRE succeeds
        firstRequest.join(5000);

        assertFalse(firstRequest.isAlive(), "the first request must not hang");
        assertEquals(2, counter.get(), "a failed EXPIRE must not delete the counter");
        assertEquals(60, ttlSeconds.get(), "a failed EXPIRE must not delete the TTL armed by another request");
    }

    @Test
    void aKeyThatLostItsTtlIsHealedByTheNextRequest() throws Exception {
        AtomicLong counter = new AtomicLong();
        AtomicLong ttlSeconds = new AtomicLong(-1);
        StringRedisTemplate template = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = valueOps(template);
        when(ops.increment(anyString())).thenAnswer(invocation -> counter.incrementAndGet());
        doThrow(new RuntimeException("expire timed out")).when(template).expire(anyString(), any(Duration.class));
        doAnswer(invocation -> {
            ttlSeconds.set(60);
            return null;
        }).when(template).expire(anyString(), any(Expiration.class), any(ExpirationOptions.class));

        RateLimitFilter filter = filter(template);

        assertEquals(200, run(filter).getStatus()); // first hit: EXPIRE fails, no TTL remains
        assertEquals(-1, ttlSeconds.get());
        assertEquals(200, run(filter).getStatus()); // next request heals the missing TTL

        assertEquals(60, ttlSeconds.get(), "the next request must re-arm the missing TTL");
        verify(template, never()).delete(anyString());
    }

    @Test
    void overBudgetRequestRearmsTheTtlSoNoLockoutCanBePermanent() throws Exception {
        StringRedisTemplate template = redisWithIncrement(invocation -> 121L);

        assertEquals(429, run(filter(template)).getStatus());

        verify(template).expire(anyString(), eq(Duration.ofSeconds(60)));
    }

    @Test
    void rejectedTaskDuringShutdownFailsOpenWithoutTouchingRedis() throws Exception {
        StringRedisTemplate template = redisWithIncrement(invocation -> 1L);
        RateLimitFilter filter = filter(template);
        filter.shutdownRedisOps();

        assertEquals(200, run(filter).getStatus());

        verifyNoInteractions(template);
    }

    @Test
    void interruptedBudgetWaitCancelsTheTaskAndPreservesTheInterrupt() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch cancelled = new CountDownLatch(1);
        StringRedisTemplate template = redisWithIncrement(invocation -> {
            started.countDown();
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException interrupted) {
                cancelled.countDown();
            }
            return 1L;
        });
        Thread caller = Thread.currentThread();
        Thread interrupter = new Thread(() -> {
            try {
                if (started.await(5, TimeUnit.SECONDS)) caller.interrupt();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });
        interrupter.start();
        try {
            assertEquals(200, run(filter(template)).getStatus());
            assertTrue(Thread.currentThread().isInterrupted(), "the interrupt flag must be preserved for the caller");
            Thread.interrupted(); // clear it so the cancellation check below can wait
            assertTrue(cancelled.await(5, TimeUnit.SECONDS),
                    "the limiter task must be cancelled when the caller is interrupted");
        } finally {
            Thread.interrupted();
            try {
                interrupter.join(5000);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Test
    void theDefaultRedisBudgetIsExactly150Ms() {
        assertEquals(150, RateLimitFilter.DEFAULT_REDIS_TIMEOUT_MS,
                "the fail-open limiter default must stay 150ms");
    }
}
