package com.mikkytrionze.churchmanagement.shared.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * T081 round-4 infra/auth push: reachable fail-closed misses in
 * {@link MetricsScrapeAuthFilter}, {@link TokenRevocationService} and
 * {@link JwtAuthFilter} against {@code jacoco.xml} (2026-12-09).
 *
 * <p>Unreachable (documented, not forced): {@code JwtAuthFilter} line 99
 * {@code !"ACTIVE"} disjunct — only ACTIVE/TEMPORARY/EXPIRED reach it and the
 * first two exit earlier, so it is always false; line 132 profile-envelope
 * fallback for a non-401/403 status — {@code writeError} is only invoked with
 * UNAUTHORIZED/FORBIDDEN, so the status half is always true.
 */
@ExtendWith(MockitoExtension.class)
class CovPushInfraRound4AuthTest {

    private static final String TOKEN = "scrape-token-at-least-32-characters-long";

    @Mock
    private JwtUtil jwtUtil;

    @Mock
    private TokenRevocationService revocationService;

    private final SecurityStateReader securityStateReader = new SecurityStateReader();

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        MDC.clear();
    }

    private static MockHttpServletRequest scrapeRequest() {
        return new MockHttpServletRequest("GET", MetricsScrapeAuthFilter.SCRAPE_PATH);
    }

    // ---------------------------------------------------------------------------------
    // MetricsScrapeAuthFilter — null configured token + MDC correlation sides
    // ---------------------------------------------------------------------------------

    @Test
    void nullConfiguredTokenFailsClosed() throws Exception {
        MetricsScrapeAuthFilter filter = new MetricsScrapeAuthFilter(null);
        MockHttpServletRequest request = scrapeRequest();
        request.addHeader("Authorization", "Bearer anything");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertNull(chain.getRequest());
        assertEquals(401, response.getStatus());
        assertNull(request.getAttribute(MetricsScrapeAuthFilter.AUTHENTICATED_ATTRIBUTE));
    }

    @Test
    void blankHeaderFallsBackToMdcCorrelation() throws Exception {
        MDC.put("correlationId", "mdc-corr");
        MetricsScrapeAuthFilter filter = new MetricsScrapeAuthFilter(TOKEN);
        MockHttpServletRequest request = scrapeRequest();
        request.addHeader("Authorization", "Bearer wrong-token");
        request.addHeader("X-Correlation-ID", "   ");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
        assertEquals("mdc-corr", response.getHeader("X-Correlation-ID"));
        assertTrue(response.getContentAsString().contains("mdc-corr"));
    }

    @Test
    void blankMdcCorrelationFallsBackToGeneratedUuid() throws Exception {
        MDC.put("correlationId", "  ");
        MetricsScrapeAuthFilter filter = new MetricsScrapeAuthFilter(TOKEN);
        MockHttpServletRequest request = scrapeRequest();
        request.addHeader("Authorization", "Bearer wrong-token");
        request.addHeader("X-Correlation-ID", "   ");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
        assertNotNull(response.getHeader("X-Correlation-ID"));
        assertFalse(response.getHeader("X-Correlation-ID").isBlank());
    }

    // ---------------------------------------------------------------------------------
    // TokenRevocationService — null/parse/exception fail-closed sides
    // ---------------------------------------------------------------------------------

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static TokenRevocationService serviceWith(StringRedisTemplate redis) {
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redis);
        return new TokenRevocationService(provider);
    }

    @Test
    void blacklistedNullJtiFailsClosed() {
        assertTrue(serviceWith(mock(StringRedisTemplate.class)).isBlacklisted(null));
    }

    @Test
    void blacklistedRedisFailureFailsClosed() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.hasKey(anyString())).thenThrow(new RuntimeException("redis down"));

        assertTrue(serviceWith(redis).isBlacklisted("jti-1"));
    }

    @Test
    void epochStaleNullRedisFailsClosed() {
        assertTrue(serviceWith(null).isEpochStale(7L, 2L));
    }

    @Test
    void epochStaleNullUserFailsClosed() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);

        assertTrue(serviceWith(redis).isEpochStale(null, 2L));
        verifyNoInteractions(redis);
    }

    @Test
    void epochStaleNullEpochStaysToleratedForLegacyTokens() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);

        assertFalse(serviceWith(redis).isEpochStale(7L, null));
        verifyNoInteractions(redis);
    }

    @Test
    void epochStaleCorruptStoredValueFailsClosed() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.get("user:perm_epoch:7")).thenReturn("not-a-number");

        assertTrue(serviceWith(redis).isEpochStale(7L, 2L));
    }

    // ---------------------------------------------------------------------------------
    // JwtAuthFilter — present-but-unparseable perm_epoch is stale, never ignored
    // ---------------------------------------------------------------------------------

    @Test
    void stringPermEpochDeniesAsStale() throws Exception {
        io.jsonwebtoken.Claims claims = io.jsonwebtoken.Jwts.claims()
                .add("type", "access")
                .add("uid", 1)
                .add("perm_epoch", "not-a-number")
                .add("must_change_password", Boolean.FALSE)
                .add("onboarding_required", Boolean.FALSE)
                .add("onboarding_missing", List.of())
                .add("cred_state", "ACTIVE")
                .add("cred_epoch", 0)
                .add("sec_state_v", 1)
                .build();
        when(jwtUtil.validateJwt("tok")).thenReturn(true);
        when(jwtUtil.getTokenIdFromToken("tok")).thenReturn("jti-9");
        when(revocationService.isBlacklisted("jti-9")).thenReturn(false);
        when(jwtUtil.getAllClaims("tok")).thenReturn(claims);
        JwtAuthFilter filter = new JwtAuthFilter(jwtUtil,
                new AccessTokenGate(revocationService, securityStateReader));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("AUTH_TOKEN_STALE"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verify(revocationService, never()).isEpochStale(any(), any());
        verify(jwtUtil, never()).getSubject(anyString());
    }
}
