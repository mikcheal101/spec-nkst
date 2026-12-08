package com.mikkytrionze.auth.security;

import com.mikkytrionze.auth.user.application.service.CredentialAuditService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialEvaluation;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialState;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.auth.user.infrastructure.security.SecurityStateFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * T191 (019; Odin L4) — the rotation gate matches on the servlet path with
 * trailing-slash trimming and context-path tolerance, and stays fail-closed
 * (denied, never allow-listed) when the path is undeterminable.
 */
@ExtendWith(MockitoExtension.class)
class SecurityStateFilterPathNormalizationTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private CredentialLifecycleService credentialLifecycleService;
    @Mock
    private CredentialAuditService credentialAuditService;
    @Mock
    private com.mikkytrionze.auth.common.infrastructure.observability.CredentialMetrics credentialMetrics;

    private SecurityStateFilter filter;

    @BeforeEach
    void setUp() {
        filter = new SecurityStateFilter(userRepository, credentialLifecycleService,
                credentialAuditService, credentialMetrics);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("gated-user", null, List.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private User gatedUser() {
        return User.builder().id(1L).username("gated-user").accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L).mustChangePassword(true).build();
    }

    private CredentialEvaluation gatedEvaluation() {
        return new CredentialEvaluation(CredentialState.TEMPORARY, true, false, false, true,
                List.of("PASSWORD"));
    }

    private MockHttpServletRequest request(String method, String servletPath,
                                           String contextPath, String requestUri) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/placeholder");
        request.setServletPath(servletPath);
        request.setContextPath(contextPath);
        request.setRequestURI(requestUri);
        return request;
    }

    @Test
    void trailingSlashRotation_reachesController() throws Exception {
        MockHttpServletRequest request = request("POST",
                "/api/v1/auth/first-login/change-password/", "", "/api/v1/auth/first-login/change-password/");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest(),
                "a trailing slash must not push a rotation call outside the allow-list");
        verifyNoInteractions(userRepository, credentialLifecycleService,
                credentialAuditService, credentialMetrics);
    }

    @Test
    void servletPathPreferredOverRawUri() throws Exception {
        // The raw URI points at a protected route, but the servlet path (what
        // the container matched) is the allow-listed refresh route.
        MockHttpServletRequest request = request("POST", "/api/v1/auth/refresh", "", "/api/v1/members");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest());
        verifyNoInteractions(userRepository, credentialLifecycleService);
    }

    @Test
    void contextPathStrippedWhenServletPathBlank() throws Exception {
        // Deployed under a context path with no servlet path set: the context
        // prefix is stripped before the allow-list match.
        MockHttpServletRequest request = request("POST", "",
                "/svc", "/svc/api/v1/auth/sign-out");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest());
        verifyNoInteractions(userRepository, credentialLifecycleService);
    }

    @Test
    void nonMatchingContextPath_fallsBackToUriAndStaysGated() throws Exception {
        when(userRepository.findByUsername("gated-user")).thenReturn(Optional.of(gatedUser()));
        when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenReturn(gatedEvaluation());
        MockHttpServletRequest request = request("GET", "", "/other", "/api/v1/members");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("ROTATION_REQUIRED"));
    }

    @Test
    void nullContextPath_fallsBackToUri() throws Exception {
        // Covers the `context != null` false side of the normalization: a
        // null context path with a blank servlet path still resolves through
        // the request URI instead of failing open or throwing.
        when(userRepository.findByUsername("gated-user")).thenReturn(Optional.empty());
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn("GET");
        when(request.getServletPath()).thenReturn("");
        when(request.getRequestURI()).thenReturn("/api/v1/members");
        when(request.getContextPath()).thenReturn(null);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("AUTH_ACCOUNT_NOT_ELIGIBLE"));
    }

    @Test
    void undeterminablePath_failsClosed() throws Exception {
        // Neither servlet path nor request URI resolves: the empty path
        // matches nothing and the request is denied, never allow-listed.
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn("GET");
        when(request.getServletPath()).thenReturn(null);
        when(request.getRequestURI()).thenReturn(null);
        when(userRepository.findByUsername("gated-user")).thenReturn(Optional.empty());
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("AUTH_ACCOUNT_NOT_ELIGIBLE"));
    }

    @Test
    void profileWriteWithTrailingSlash_reachesControllerWhenProfileGated() throws Exception {
        User user = User.builder().id(6L).username("gated-user").accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L).profileRequired(true).build();
        when(userRepository.findByUsername("gated-user")).thenReturn(Optional.of(user));
        when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenReturn(new CredentialEvaluation(CredentialState.ACTIVE, false, false, true, true,
                        List.of("PROFILE")));
        MockHttpServletRequest request = request("PUT", "/api/v1/auth/onboarding/profile/", "",
                "/api/v1/auth/onboarding/profile/");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest());
    }

    @Test
    void emptyPath_resolvesEmptyAndStaysGated() throws Exception {
        // Covers the `path.length() > 1` false side: an empty (but non-null)
        // path matches nothing and stays fail-closed.
        MockHttpServletRequest request = request("GET", "", "", "");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("AUTH_ACCOUNT_NOT_ELIGIBLE"));
    }

    @Test
    void putToNonProfilePath_staysGatedForProfileOnlyAccount() throws Exception {
        // Covers the allow-list-equality false side: a PUT that is not the
        // profile write stays denied for a profile-gated account.
        User user = User.builder().id(6L).username("gated-user").accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L).profileRequired(true).build();
        when(userRepository.findByUsername("gated-user")).thenReturn(Optional.of(user));
        when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenReturn(new CredentialEvaluation(CredentialState.ACTIVE, false, false, true, true,
                        List.of("PROFILE")));
        MockHttpServletRequest request = request("PUT", "/api/v1/members", "", "/api/v1/members");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("AUTH_SECURITY_STATE_REQUIRED"));
    }
}
