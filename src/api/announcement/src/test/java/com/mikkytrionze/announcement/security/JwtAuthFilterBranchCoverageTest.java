package com.mikkytrionze.announcement.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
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
 * invalid/blacklisted/stale rejection bodies, access-token type enforcement, and
 * usable versus present-but-unusable {@code uid}/{@code perm_epoch} claims.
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
        when(jwtUtil.getAllClaims("tok")).thenReturn(Map.of("type", "access", "uid", 5L, "perm_epoch", 3L));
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
        when(jwtUtil.getAllClaims("tok")).thenReturn(Map.of("type", "access", "uid", 5L, "perm_epoch", 9L));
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

    private void stubValidSignature(String jti) {
        when(jwtUtil.validateJwt("tok")).thenReturn(true);
        when(jwtUtil.getTokenIdFromToken("tok")).thenReturn(jti);
        when(revocationService.isBlacklisted(jti)).thenReturn(false);
    }

    private void assertStaleDenial(MockHttpServletResponse response) throws Exception {
        assertThat(chained).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("AUTH_TOKEN_STALE");
    }

    @Test
    void missingTypeClaimIsDeniedLikeApiService() throws Exception {
        stubValidSignature("jti-1");
        when(jwtUtil.getAllClaims("tok")).thenReturn(Map.of("uid", 5L, "perm_epoch", 9L));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(requestWithToken("tok", "cid-5"), response, chain());

        assertStaleDenial(response);
        verify(revocationService, never()).isEpochStale(any(), any());
    }

    @Test
    void refreshTokenTypeIsDenied() throws Exception {
        stubValidSignature("jti-1");
        when(jwtUtil.getAllClaims("tok")).thenReturn(Map.of("type", "refresh", "uid", 5L));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(requestWithToken("tok", "cid-6"), response, chain());

        assertStaleDenial(response);
        verify(revocationService, never()).isEpochStale(any(), any());
    }

    @Test
    void presentButUnusableUidIsDenied() throws Exception {
        stubValidSignature("jti-1");
        when(jwtUtil.getAllClaims("tok")).thenReturn(Map.of("type", "access", "uid", "five"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(requestWithToken("tok", "cid-7"), response, chain());

        assertStaleDenial(response);
        verify(revocationService, never()).isEpochStale(any(), any());
    }

    @Test
    void presentButUnusableEpochIsDenied() throws Exception {
        stubValidSignature("jti-1");
        when(jwtUtil.getAllClaims("tok")).thenReturn(Map.of("type", "access", "uid", 5L, "perm_epoch", "nine"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(requestWithToken("tok", "cid-8"), response, chain());

        assertStaleDenial(response);
        verify(revocationService, never()).isEpochStale(any(), any());
    }

    @Test
    void fractionalEpochIsDenied() throws Exception {
        stubValidSignature("jti-1");
        when(jwtUtil.getAllClaims("tok")).thenReturn(Map.of("type", "access", "uid", 5L, "perm_epoch", 3.5d));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(requestWithToken("tok", "cid-9"), response, chain());

        assertStaleDenial(response);
    }

    @Test
    void nanEpochIsDenied() throws Exception {
        stubValidSignature("jti-1");
        when(jwtUtil.getAllClaims("tok")).thenReturn(Map.of("type", "access", "uid", 5L, "perm_epoch", Double.NaN));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(requestWithToken("tok", "cid-10"), response, chain());

        assertStaleDenial(response);
    }

    @Test
    void malformedUidAndEpochAreDeniedIndependently() throws Exception {
        stubValidSignature("jti-1");
        when(jwtUtil.getAllClaims("tok")).thenReturn(Map.of("type", "access", "uid", "five", "perm_epoch", "nine"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(requestWithToken("tok", "cid-11"), response, chain());

        assertStaleDenial(response);
        verify(revocationService, never()).isEpochStale(any(), any());
    }

    @Test
    void numericStringClaimsAreAccepted() throws Exception {
        stubValidSignature("jti-1");
        when(jwtUtil.getAllClaims("tok")).thenReturn(Map.of("type", "access", "uid", "5", "perm_epoch", "9"));
        when(revocationService.isEpochStale(5L, 9L)).thenReturn(false);
        when(jwtUtil.getSubject("tok")).thenReturn("bob");
        when(jwtUtil.getClaim("tok", "authorities", List.class)).thenReturn(List.of("ROLE_USER"));

        filter.doFilter(requestWithToken("tok", "cid-12"), new MockHttpServletResponse(), chain());

        assertThat(chained).isTrue();
        verify(revocationService).isEpochStale(5L, 9L);
    }

    @Test
    void legacyTokenWithoutEpochIsAdmitted() throws Exception {
        stubValidSignature("jti-1");
        when(jwtUtil.getAllClaims("tok")).thenReturn(Map.of("type", "access"));
        when(revocationService.isEpochStale(null, null)).thenReturn(false);
        when(jwtUtil.getSubject("tok")).thenReturn("legacy");

        filter.doFilter(requestWithToken("tok", "cid-13"), new MockHttpServletResponse(), chain());

        assertThat(chained).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getName()).isEqualTo("legacy");
    }

    @Test
    void nullAuthoritiesDefaultToEmpty() throws Exception {
        when(jwtUtil.validateJwt("tok")).thenReturn(true);
        when(jwtUtil.getTokenIdFromToken("tok")).thenReturn("jti-1");
        when(revocationService.isBlacklisted("jti-1")).thenReturn(false);
        when(jwtUtil.getAllClaims("tok")).thenReturn(Map.of("type", "access"));
        when(revocationService.isEpochStale(null, null)).thenReturn(false);
        when(jwtUtil.getSubject("tok")).thenReturn("carol");
        when(jwtUtil.getClaim("tok", "authorities", List.class)).thenReturn(null);

        filter.doFilter(requestWithToken("tok", "cid-14"), new MockHttpServletResponse(), chain());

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
