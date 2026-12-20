package com.mikkytrionze.announcement.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import jakarta.servlet.FilterChain;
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
 * Pins the fail-closed claim paths of {@link JwtAuthFilter}: claims that cannot be read,
 * claims that are absent, and present-but-unusable {@code perm_epoch} shapes all deny.
 */
@ExtendWith(MockitoExtension.class)
class JwtAuthFilterFailClosedClaimsTest {

    @Mock private JwtUtil jwtUtil;
    @Mock private TokenRevocationService revocationService;

    private JwtAuthFilter filter;
    private AtomicBoolean chained;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        filter = new JwtAuthFilter(jwtUtil, revocationService);
        chained = new AtomicBoolean(false);
        when(jwtUtil.validateJwt("tok")).thenReturn(true);
        when(jwtUtil.getTokenIdFromToken("tok")).thenReturn("jti-1");
        when(revocationService.isBlacklisted("jti-1")).thenReturn(false);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private FilterChain chain() {
        return (request, response) -> chained.set(true);
    }

    private MockHttpServletRequest requestWithToken() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/announcements");
        request.addHeader(AuthHeaders.AUTHORIZATION, "Bearer tok");
        return request;
    }

    private void assertStaleDenial(MockHttpServletResponse response) throws Exception {
        assertThat(chained).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("AUTH_TOKEN_STALE");
    }

    @Test
    void nullClaimsAreDenied() throws Exception {
        // Mockito returns an empty map for Map-returning methods when unstubbed, which never
        // reaches the claims == null guard, so the null map is forced explicitly.
        doReturn(null).when(jwtUtil).getAllClaims("tok");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(requestWithToken(), response, chain());

        assertStaleDenial(response);
    }

    @Test
    void unreadableClaimsAreDenied() throws Exception {
        when(jwtUtil.getAllClaims("tok")).thenThrow(new RuntimeException("malformed"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(requestWithToken(), response, chain());

        assertStaleDenial(response);
    }

    @Test
    void everyUnusableEpochShapeIsDenied() throws Exception {
        when(jwtUtil.getAllClaims("tok")).thenReturn(
                claimsWithEpoch(" "),
                claimsWithEpoch(Boolean.TRUE),
                claimsWithEpoch("99999999999999999999"),
                claimsWithEpoch(Double.POSITIVE_INFINITY));
        for (int i = 0; i < 4; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(requestWithToken(), response, chain());

            assertStaleDenial(response);
        }
        verify(revocationService, never()).isEpochStale(any(), any());
    }

    private static Map<String, Object> claimsWithEpoch(Object epoch) {
        return Map.of("type", "access", "uid", 5L, "perm_epoch", epoch);
    }
}
