package com.mikkytrionze.churchmanagement.shared.security;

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
 * Proves the {@code @Value} constructor parameters on {@link RateLimitFilter} resolve through a real
 * Spring context (defaults and overrides) and that the resolved budget drives the 429 decision.
 *
 * <p>Uses a minimal {@link AnnotationConfigApplicationContext} with a mocked Redis counter instead of
 * a full {@code @SpringBootTest}: no database, no network, fixed increment values, so there is no
 * timing or infrastructure source of flakiness.
 */
class RateLimitFilterWiringTest {

    private static final String GENERAL_PATH = "/api/v1/members";
    private static final String SEARCH_PATH = "/api/v1/search";

    @Test
    void defaultBudgetIs120ForGeneralPaths() throws Exception {
        assertEquals(200, status(Map.of(), 120L, GENERAL_PATH), "the 120th request must pass");
        assertEquals(429, status(Map.of(), 121L, GENERAL_PATH), "the 121st request must be limited");
    }

    @Test
    void defaultSearchBudgetIs600ForTheSearchPath() throws Exception {
        assertEquals(200, status(Map.of(), 600L, SEARCH_PATH), "the 600th search request must pass");
        assertEquals(429, status(Map.of(), 601L, SEARCH_PATH), "the 601st search request must be limited");
    }

    @Test
    void propertiesOverrideBothBudgets() throws Exception {
        Map<String, String> overrides = Map.of(
                "app.rate-limit.budget-per-minute", "1500",
                "app.rate-limit.search-budget-per-minute", "2500");

        assertEquals(200, status(overrides, 1500L, GENERAL_PATH));
        assertEquals(429, status(overrides, 1501L, GENERAL_PATH));
        assertEquals(200, status(overrides, 2500L, SEARCH_PATH));
        assertEquals(429, status(overrides, 2501L, SEARCH_PATH));
    }

    private static int status(Map<String, String> properties, long counter, String path) throws Exception {
        MockEnvironment environment = new MockEnvironment();
        properties.forEach(environment::setProperty);

        try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext()) {
            ctx.setEnvironment(environment);
            ctx.registerBean(StringRedisTemplate.class, () -> redisReturning(counter));
            ctx.register(RateLimitFilter.class);
            ctx.refresh();

            MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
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
