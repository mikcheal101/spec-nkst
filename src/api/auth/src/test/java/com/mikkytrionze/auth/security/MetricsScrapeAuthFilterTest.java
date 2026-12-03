package com.mikkytrionze.auth.security;

import com.mikkytrionze.auth.user.infrastructure.security.MetricsScrapeAuthFilter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T066. Prometheus authenticates with a dedicated scrape credential that only unlocks the
 * exact actuator metrics path; any other path and any blank/mismatched credential fails closed.
 */
class MetricsScrapeAuthFilterTest {

    private static final String TOKEN = "scrape-token-at-least-32-characters-long";

    private static MockHttpServletRequest request(String path) {
        return new MockHttpServletRequest("GET", path);
    }

    private static boolean chainInvoked(MetricsScrapeAuthFilter filter,
                                        MockHttpServletRequest request,
                                        MockHttpServletResponse response) throws Exception {
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        return chain.getRequest() != null;
    }

    @Test
    void authenticatesTheExactScrapePathWithTheConfiguredBearerToken() throws Exception {
        MetricsScrapeAuthFilter filter = new MetricsScrapeAuthFilter(TOKEN);
        MockHttpServletRequest request = request(MetricsScrapeAuthFilter.SCRAPE_PATH);
        request.addHeader("Authorization", "Bearer " + TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertTrue(chainInvoked(filter, request, response));
        assertTrue(Boolean.TRUE.equals(request.getAttribute(MetricsScrapeAuthFilter.AUTHENTICATED_ATTRIBUTE)));
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(authentication);
        assertEquals("metrics-scraper", authentication.getName());
        assertTrue(authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_METRICS_SCRAPER".equals(a.getAuthority())));
    }

    @Test
    void rejectsMissingBlankAndWrongTokensWithoutReachingTheChain() throws Exception {
        MetricsScrapeAuthFilter filter = new MetricsScrapeAuthFilter(TOKEN);
        for (String header : new String[]{null, "", "Bearer ", "Bearer wrong-token", TOKEN}) {
            MockHttpServletRequest request = request(MetricsScrapeAuthFilter.SCRAPE_PATH);
            if (header != null) request.addHeader("Authorization", header);
            MockHttpServletResponse response = new MockHttpServletResponse();

            assertFalse(chainInvoked(filter, request, response), "denied request must not reach the chain");
            assertEquals(401, response.getStatus());
            assertNull(request.getAttribute(MetricsScrapeAuthFilter.AUTHENTICATED_ATTRIBUTE));
        }
    }

    @Test
    void aBlankConfiguredTokenFailsClosed() throws Exception {
        MetricsScrapeAuthFilter filter = new MetricsScrapeAuthFilter("");
        MockHttpServletRequest request = request(MetricsScrapeAuthFilter.SCRAPE_PATH);
        request.addHeader("Authorization", "Bearer anything");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertFalse(chainInvoked(filter, request, response));
        assertEquals(401, response.getStatus());
    }

    @Test
    void everyOtherPathIsLeftToTheNormalSecurityChain() throws Exception {
        MetricsScrapeAuthFilter filter = new MetricsScrapeAuthFilter(TOKEN);
        for (String path : new String[]{"/actuator", "/actuator/health", "/actuator/prometheus/",
                "/api/v1/search", "/actuator/prometheus/extra"}) {
            MockHttpServletRequest request = request(path);
            MockHttpServletResponse response = new MockHttpServletResponse();

            assertTrue(chainInvoked(filter, request, response), "path must not be scrape-authenticated: " + path);
            assertNull(request.getAttribute(MetricsScrapeAuthFilter.AUTHENTICATED_ATTRIBUTE));
        }
    }
}
