package com.mikkytrionze.announcement.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import jakarta.servlet.FilterChain;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Closes the {@link JwtAuthFilter} branches: token extraction variants, the
 * invalid/blacklisted/stale rejection bodies, and numeric versus non-numeric
 * {@code uid}/{@code perm_epoch} claims.
 */
@ExtendWith(MockitoExtension.class)
class JwtAuthFilterBranchCoverageTest {

    @Mock private JwtUtil jwtUtil;
    @Mock private TokenRevocationService revocationService;

    private JwtAuthFilter filter;
    private AtomicBoolean chained;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        filter = new JwtAuthFilter(jwtUtil, revocationService);
        chained = new AtomicBoolean(false);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private FilterChain chain() {
        return (request, response) -> chained.set(true);
    }

    private MockHttpServletRequest requestWithToken(String token, String correlationId) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/announcements");
        if (token != null) {
            request.addHeader(AuthHeaders.AUTHORIZATION, "Bearer " + token);
        }
        if (correlationId != null) {
            request.addHeader("X-Correlation-ID", correlationId);
        }
        return request;
    }

    @Test
    void missingTokenProceedsWithoutAuthentication() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(requestWithToken(null, null), response, chain());

        assertThat(chained).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(response.getHeader("X-Correlation-ID")).isNotBlank();
    }

    @Test
    void nonBearerSchemeProceedsWithoutAuthentication() throws Exception {
        MockHttpServletRequest request = requestWithToken(null, "cid-basic");
        request.addHeader(AuthHeaders.AUTHORIZATION, "Basic abc");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain());

        assertThat(chained).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void invalidTokenWritesUnauthorized() throws Exception {
        when(jwtUtil.validateJwt("bad")).thenReturn(false);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(requestWithToken("bad", "cid-1"), response, chain());

        assertThat(chained).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("X-Correlation-ID")).isEqualTo("cid-1");
        assertThat(response.getContentAsString()).contains("AUTH_UNAUTHORIZED");
        assertThat(response.getContentAsString()).contains("cid-1");
    }

    @Test
    void blacklistedTokenWritesRevoked() throws Exception {
        when(jwtUtil.validateJwt("tok")).thenReturn(true);
        when(jwtUtil.getTokenIdFromToken("tok")).thenReturn("jti-1");
        when(revocationService.isBlacklisted("jti-1")).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(requestWithToken("tok", "cid-2"), response, chain());

        assertThat(chained).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("AUTH_TOKEN_REVOKED");
    }

    @Test
    void staleEpochWritesStale() throws Exception {
        when(jwtUtil.validateJwt("tok")).thenReturn(true);
        when(jwtUtil.getTokenIdFromToken("tok")).thenReturn("jti-1");
        when(revocationService.isBlacklisted("jti-1")).thenReturn(false);
        when(jwtUtil.getAllClaims("tok")).thenReturn(Map.of("uid", 5L, "perm_epoch", 3L));
        when(revocationService.isEpochStale(5L, 3L)).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(requestWithToken("tok", "cid-3"), response, chain());

        assertThat(chained).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("AUTH_TOKEN_STALE");
    }

    @Test
    void validTokenAuthenticatesWithAuthorities() throws Exception {
        when(jwtUtil.validateJwt("tok")).thenReturn(true);
        when(jwtUtil.getTokenIdFromToken("tok")).thenReturn("jti-1");
        when(revocationService.isBlacklisted("jti-1")).thenReturn(false);
        when(jwtUtil.getAllClaims("tok")).thenReturn(Map.of("uid", 5L, "perm_epoch", 9L));
        when(revocationService.isEpochStale(5L, 9L)).thenReturn(false);
        when(jwtUtil.getSubject("tok")).thenReturn("alice");
        when(jwtUtil.getClaim("tok", "authorities", List.class)).thenReturn(List.of("ROLE_USER"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(requestWithToken("tok", "cid-4"), response, chain());

        assertThat(chained).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getName()).isEqualTo("alice");
        assertThat(response.getHeader("X-Correlation-ID")).isEqualTo("cid-4");
    }

    @Test
    void nonNumericClaimsAreTreatedAsAbsent() throws Exception {
        when(jwtUtil.validateJwt("tok")).thenReturn(true);
        when(jwtUtil.getTokenIdFromToken("tok")).thenReturn("jti-1");
        when(revocationService.isBlacklisted("jti-1")).thenReturn(false);
        when(jwtUtil.getAllClaims("tok")).thenReturn(Map.of("uid", "five", "perm_epoch", "nine"));
        when(revocationService.isEpochStale(null, null)).thenReturn(false);
        when(jwtUtil.getSubject("tok")).thenReturn("bob");
        when(jwtUtil.getClaim("tok", "authorities", List.class)).thenReturn(List.of("ROLE_USER"));

        filter.doFilter(requestWithToken("tok", "cid-5"), new MockHttpServletResponse(), chain());

        assertThat(chained).isTrue();
        verify(revocationService).isEpochStale(null, null);
    }

    @Test
    void nullAuthoritiesDefaultToEmpty() throws Exception {
        when(jwtUtil.validateJwt("tok")).thenReturn(true);
        when(jwtUtil.getTokenIdFromToken("tok")).thenReturn("jti-1");
        when(revocationService.isBlacklisted("jti-1")).thenReturn(false);
        when(jwtUtil.getAllClaims("tok")).thenReturn(Map.of());
        when(revocationService.isEpochStale(null, null)).thenReturn(false);
        when(jwtUtil.getSubject("tok")).thenReturn("carol");
        when(jwtUtil.getClaim("tok", "authorities", List.class)).thenReturn(null);

        filter.doFilter(requestWithToken("tok", "cid-6"), new MockHttpServletResponse(), chain());

        assertThat(chained).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities()).isEmpty();
    }

    @Test
    void blankCorrelationIdIsRegenerated() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(requestWithToken(null, "   "), response, chain());

        assertThat(chained).isTrue();
        assertThat(response.getHeader("X-Correlation-ID")).isNotBlank();
    }
}
