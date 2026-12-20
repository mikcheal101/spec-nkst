package com.mikkytrionze.announcement.security;

import static org.assertj.core.api.Assertions.assertThat;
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
 * Pins that the legal integral claim types {@link Integer}, {@link Short} and
 * {@link Byte} keep {@link Long}'s semantics in {@code JwtAuthFilter.parseIntegral}:
 * a fresh epoch is admitted and a stale epoch is denied, exactly as for a
 * {@code Long} claim.
 */
@ExtendWith(MockitoExtension.class)
class JwtAuthFilterIntegralClaimsTest {

    @Mock private JwtUtil jwtUtil;
    @Mock private TokenRevocationService revocationService;

    private JwtAuthFilter filter;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        filter = new JwtAuthFilter(jwtUtil, revocationService);
        when(jwtUtil.validateJwt("tok")).thenReturn(true);
        when(jwtUtil.getTokenIdFromToken("tok")).thenReturn("jti-1");
        when(revocationService.isBlacklisted("jti-1")).thenReturn(false);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void integerClaimsAreAdmittedLikeLong() throws Exception {
        assertAdmitted(5);
    }

    @Test
    void integerClaimsAreDeniedOnStaleEpochLikeLong() throws Exception {
        assertDeniedOnStaleEpoch(5);
    }

    @Test
    void shortClaimsAreAdmittedLikeLong() throws Exception {
        assertAdmitted((short) 5);
    }

    @Test
    void byteClaimsAreAdmittedLikeLong() throws Exception {
        assertAdmitted((byte) 5);
    }

    @Test
    void shortClaimsAreDeniedOnStaleEpochLikeLong() throws Exception {
        assertDeniedOnStaleEpoch((short) 5);
    }

    @Test
    void byteClaimsAreDeniedOnStaleEpochLikeLong() throws Exception {
        assertDeniedOnStaleEpoch((byte) 5);
    }

    private void assertAdmitted(Number claim) throws Exception {
        when(jwtUtil.getAllClaims("tok")).thenReturn(claims(claim));
        when(revocationService.isEpochStale(5L, 5L)).thenReturn(false);
        when(jwtUtil.getSubject("tok")).thenReturn("alice");
        AtomicBoolean chained = new AtomicBoolean(false);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request(), response, chain(chained));

        assertThat(chained).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
        verify(revocationService).isEpochStale(5L, 5L);
    }

    private void assertDeniedOnStaleEpoch(Number claim) throws Exception {
        when(jwtUtil.getAllClaims("tok")).thenReturn(claims(claim));
        when(revocationService.isEpochStale(5L, 5L)).thenReturn(true);
        AtomicBoolean chained = new AtomicBoolean(false);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request(), response, chain(chained));

        assertThat(chained).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("AUTH_TOKEN_STALE");
    }

    private static Map<String, Object> claims(Number value) {
        return Map.of("type", "access", "uid", value, "perm_epoch", value);
    }

    private static FilterChain chain(AtomicBoolean chained) {
        return (request, response) -> chained.set(true);
    }

    private static MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/announcements");
        request.addHeader(AuthHeaders.AUTHORIZATION, "Bearer tok");
        return request;
    }
}
