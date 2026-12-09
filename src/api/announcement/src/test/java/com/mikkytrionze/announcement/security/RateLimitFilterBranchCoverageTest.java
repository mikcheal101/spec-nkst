package com.mikkytrionze.announcement.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Closes the {@link RateLimitFilter} branches: absent Redis, a missing counter,
 * first-hit expiry, the exact budget boundary, the 429 envelope, and a Redis
 * failure that fails open.
 */
@ExtendWith(MockitoExtension.class)
class RateLimitFilterBranchCoverageTest {

    private static final String PATH = "/api/v1/announcements";

    @Mock private ObjectProvider<StringRedisTemplate> redisProvider;
    @Mock private StringRedisTemplate redis;
    @Mock private ValueOperations<String, String> operations;

    private RateLimitFilter filterWith(RedisMode mode, long counter) {
        if (mode == RedisMode.ABSENT) {
            when(redisProvider.getIfAvailable()).thenReturn(null);
        } else {
            when(redisProvider.getIfAvailable()).thenReturn(redis);
            when(redis.opsForValue()).thenReturn(operations);
            if (mode == RedisMode.THROWS) {
                when(operations.increment(anyString())).thenThrow(new RuntimeException("redis down"));
            } else {
                Long value = mode == RedisMode.NULL_COUNTER ? null : counter;
                when(operations.increment(anyString())).thenReturn(value);
            }
        }
        return new RateLimitFilter(redisProvider, 120);
    }

    private MockHttpServletRequest request(String correlationId) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", PATH);
        request.setRemoteAddr("10.0.0.7");
        if (correlationId != null) {
            request.addHeader("X-Correlation-ID", correlationId);
        }
        return request;
    }

    @Test
    void absentRedisPassesThrough() throws Exception {
        AtomicBoolean chained = new AtomicBoolean(false);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filterWith(RedisMode.ABSENT, 0).doFilter(request(null), response,
                (req, res) -> chained.set(true));

        assertThat(chained).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void nullCounterPassesThrough() throws Exception {
        AtomicBoolean chained = new AtomicBoolean(false);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filterWith(RedisMode.NULL_COUNTER, 0).doFilter(request(null), response,
                (req, res) -> chained.set(true));

        assertThat(chained).isTrue();
        verify(redis, never()).expire("rl:ann:10.0.0.7:" + PATH, Duration.ofSeconds(60));
    }

    @Test
    void firstHitSetsExpiryAndPassesThrough() throws Exception {
        AtomicBoolean chained = new AtomicBoolean(false);

        filterWith(RedisMode.VALUE, 1L).doFilter(request(null), new MockHttpServletResponse(),
                (req, res) -> chained.set(true));

        assertThat(chained).isTrue();
        verify(redis).expire("rl:ann:10.0.0.7:" + PATH, Duration.ofSeconds(60));
    }

    @Test
    void exactBudgetPassesThrough() throws Exception {
        AtomicBoolean chained = new AtomicBoolean(false);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filterWith(RedisMode.VALUE, 120L).doFilter(request(null), response,
                (req, res) -> chained.set(true));

        assertThat(chained).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void overBudgetWritesRateLimitedEnvelope() throws Exception {
        AtomicBoolean chained = new AtomicBoolean(false);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filterWith(RedisMode.VALUE, 121L).doFilter(request("cid-rl"), response,
                (req, res) -> chained.set(true));

        assertThat(chained).isFalse();
        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("Retry-After")).isEqualTo("60");
        assertThat(response.getHeader("X-Correlation-ID")).isEqualTo("cid-rl");
        assertThat(response.getContentAsString()).contains("RATE_LIMITED");
        assertThat(response.getContentAsString()).contains("cid-rl");
    }

    @Test
    void overBudgetWithoutCorrelationGeneratesOne() throws Exception {
        AtomicBoolean chained = new AtomicBoolean(false);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filterWith(RedisMode.VALUE, 500L).doFilter(request("   "), response,
                (req, res) -> chained.set(true));

        assertThat(chained).isFalse();
        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("X-Correlation-ID")).isNotBlank();
    }

    @Test
    void redisFailureFailsOpen() throws Exception {
        AtomicBoolean chained = new AtomicBoolean(false);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filterWith(RedisMode.THROWS, 0).doFilter(request(null), response,
                (req, res) -> chained.set(true));

        assertThat(chained).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    private enum RedisMode {
        ABSENT,
        NULL_COUNTER,
        VALUE,
        THROWS
    }
}
