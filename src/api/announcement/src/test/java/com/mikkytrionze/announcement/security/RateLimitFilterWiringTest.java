package com.mikkytrionze.announcement.security;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Proves the {@code @Value} constructor parameter on {@link RateLimitFilter} resolves through a real
 * Spring context (default and override) and drives the 429 decision. Minimal context plus a mocked
 * Redis counter: no database, no network, no timing dependency.
 */
class RateLimitFilterWiringTest {

    private static final String PATH = "/api/v1/announcements";

    @Test
    void defaultBudgetIs120() throws Exception {
        assertEquals(200, status(Map.of(), 120L), "the 120th request must pass");
        assertEquals(429, status(Map.of(), 121L), "the 121st request must be limited");
    }

    @Test
    void propertyOverridesBudget() throws Exception {
        assertEquals(200, status(Map.of("app.rate-limit.budget-per-minute", "1500"), 1500L));
        assertEquals(429, status(Map.of("app.rate-limit.budget-per-minute", "1500"), 1501L));
    }

    private static int status(Map<String, String> properties, long counter) throws Exception {
        MockEnvironment environment = new MockEnvironment();
        properties.forEach(environment::setProperty);

        try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext()) {
            ctx.setEnvironment(environment);
            ctx.registerBean(StringRedisTemplate.class, () -> redisReturning(counter));
            ctx.register(RateLimitFilter.class);
            ctx.refresh();

            MockHttpServletRequest request = new MockHttpServletRequest("GET", PATH);
            MockHttpServletResponse response = new MockHttpServletResponse();
            ctx.getBean(RateLimitFilter.class).doFilter(request, response, new MockFilterChain());
            return response.getStatus();
        }
    }

    private static StringRedisTemplate redisReturning(long counter) {
        StringRedisTemplate template = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(template.opsForValue()).thenReturn(ops);
        when(ops.increment(anyString())).thenReturn(counter);
        return template;
    }
}
