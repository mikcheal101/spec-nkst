package com.mikkytrionze.auth.security;

import com.mikkytrionze.auth.common.infrastructure.observability.CredentialMetrics;
import com.mikkytrionze.auth.user.application.service.CredentialAuditService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialEvaluation;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialState;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.auth.user.infrastructure.security.SecurityStateFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * US2/T048. The filter is the authoritative DB-state gate: it decides routes from database
 * credential/profile state only. Token authenticity, expiry, epoch and claim shape belong to
 * {@code AuthTokenFilter}, so these tests never provide claims at all.
 *
 * <p>T099 (019 residual) scope note: {@code 403 ROTATION_REQUIRED} is the sole
 * 019-mobile-facing gate. The {@code AUTH_SECURITY_STATE_REQUIRED} (profile-only /
 * undeterminable) and {@code 401 AUTH_ACCOUNT_NOT_ELIGIBLE} (disabled/suspended/deleted/
 * unknown) assertions below are explicitly scoped as pre-019 admin/legacy surfaces
 * (011 identity-credentials contract), retained unchanged under the additive-only rule.</p>
 */
@ExtendWith(MockitoExtension.class)
class SecurityStateFilterTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private CredentialLifecycleService credentialLifecycleService;
    @Mock
    private CredentialAuditService credentialAuditService;
    @Mock
    private CredentialMetrics credentialMetrics;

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

    private MockHttpServletResponse run(String path) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    private CredentialEvaluation gatedEvaluation(String... missing) {
        return new CredentialEvaluation(CredentialState.TEMPORARY, true, false, false, true,
                List.of(missing));
    }

    private CredentialEvaluation activeEvaluation() {
        return new CredentialEvaluation(CredentialState.ACTIVE, false, false, false, false, List.of());
    }

    private User activeUser() {
        return User.builder().id(1L).username("gated-user").accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L).mustChangePassword(true).build();
    }

    @Test
    void deniesGatedAccountOnProtectedRouteWith403() throws Exception {
        when(userRepository.findByUsername("gated-user")).thenReturn(Optional.of(activeUser()));
        when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenReturn(gatedEvaluation("PASSWORD"));

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("ROTATION_REQUIRED"));
        assertNull(chain.getRequest());
        verify(credentialAuditService).record(eq(CredentialAuditService.SECURITY_STATE_DENIED),
                eq(1L), eq("DENIED"), eq("GATED_ROUTE"), eq(1L), eq("gated-user"));
    }

    @Test
    void deniesProfileIncompleteAccountWith403() throws Exception {
        User user = User.builder().id(2L).username("gated-user").accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L).profileRequired(true).build();
        when(userRepository.findByUsername("gated-user")).thenReturn(Optional.of(user));
        when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenReturn(new CredentialEvaluation(CredentialState.ACTIVE, false, false, true, true,
                        List.of("PROFILE")));

        MockHttpServletResponse response = run("/api/v1/members");

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("AUTH_SECURITY_STATE_REQUIRED"));
    }

    @Test
    void undeterminableDatabaseStateFailsClosedWith403() throws Exception {
        when(userRepository.findByUsername("gated-user")).thenReturn(Optional.of(activeUser()));
        when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenThrow(new IllegalStateException("state unavailable"));

        MockHttpServletResponse response = run("/api/v1/members");

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("AUTH_SECURITY_STATE_REQUIRED"));
        verify(credentialAuditService).record(eq(CredentialAuditService.SECURITY_STATE_DENIED),
                eq(1L), eq("DENIED"), eq("STATE_UNDETERMINABLE"), eq(1L), eq("gated-user"));
    }

    @Test
    void disabledAccountIsDeniedWith401NotEligible() throws Exception {
        when(userRepository.findByUsername("gated-user")).thenReturn(Optional.of(
                User.builder().id(3L).username("gated-user").accountStatus(AccountStatus.DISABLED).build()));

        MockHttpServletResponse response = run("/api/v1/members");

        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("AUTH_ACCOUNT_NOT_ELIGIBLE"));
        verify(credentialAuditService).record(eq(CredentialAuditService.SECURITY_STATE_DENIED),
                eq(3L), eq("DENIED"), eq("ACCOUNT_NOT_ELIGIBLE"), eq(3L), eq("gated-user"));
        verify(credentialLifecycleService, never()).evaluate(any(), any());
    }

    @Test
    void suspendedAccountIsDeniedWith401NotEligible() throws Exception {
        when(userRepository.findByUsername("gated-user")).thenReturn(Optional.of(
                User.builder().id(4L).username("gated-user").accountStatus(AccountStatus.SUSPENDED).build()));

        MockHttpServletResponse response = run("/api/v1/members");

        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("AUTH_ACCOUNT_NOT_ELIGIBLE"));
    }

    @Test
    void deletedOrUnknownAccountIsDeniedWith401NotEligible() throws Exception {
        when(userRepository.findByUsername("gated-user")).thenReturn(Optional.empty());

        MockHttpServletResponse response = run("/api/v1/members");

        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("AUTH_ACCOUNT_NOT_ELIGIBLE"));
        verify(credentialLifecycleService, never()).evaluate(any(), any());
    }

    @Test
    void allowListsExactlyTheFirstLoginRotationRoute() throws Exception {
        assertAllowed("POST", "/api/v1/auth/first-login/change-password");
    }

    @Test
    void allowListsOnlyTheTwoOnboardingRoutes() throws Exception {
        assertAllowed("GET", "/api/v1/auth/onboarding/status");

        // Rotation-gated accounts cannot use the profile write; onboarding
        // completes after rotation.
        when(userRepository.findByUsername("gated-user")).thenReturn(Optional.of(activeUser()));
        when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenReturn(gatedEvaluation("PASSWORD"));

        MockHttpServletResponse response =
                runWithMethod("PUT", "/api/v1/auth/onboarding/profile");

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("ROTATION_REQUIRED"));
    }

    @Test
    void profileGatedAccountKeepsOnboardingProfileWriteReachable() throws Exception {
        User user = User.builder().id(6L).username("gated-user").accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L).profileRequired(true).build();
        when(userRepository.findByUsername("gated-user")).thenReturn(Optional.of(user));
        when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenReturn(new CredentialEvaluation(CredentialState.ACTIVE, false, false, true, true,
                        List.of("PROFILE")));

        MockHttpServletRequest request =
                new MockHttpServletRequest("PUT", "/api/v1/auth/onboarding/profile");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest());
    }

    @Test
    void allowListsRefresh() throws Exception {
        assertAllowed("POST", "/api/v1/auth/refresh");
    }

    @Test
    void allowListsSignOut() throws Exception {
        assertAllowed("POST", "/api/v1/auth/sign-out");
    }

    @Test
    void deniesOnboardingRoutesCalledWithTheWrongMethod() throws Exception {
        when(userRepository.findByUsername("gated-user")).thenReturn(Optional.of(activeUser()));
        when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenReturn(gatedEvaluation("PASSWORD"));

        assertEquals(403, runWithMethod("POST", "/api/v1/auth/onboarding/status").getStatus());
        assertEquals(403, runWithMethod("GET", "/api/v1/auth/onboarding/profile").getStatus());
        assertEquals(403, runWithMethod("DELETE", "/api/v1/auth/onboarding/profile").getStatus());
    }

    @Test
    void doesNotAllowLookalikeRoutesOutsideTheAllowList() throws Exception {
        when(userRepository.findByUsername("gated-user")).thenReturn(Optional.of(activeUser()));
        when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenReturn(gatedEvaluation("PASSWORD"));

        MockHttpServletResponse response = run("/api/v1/members/first-login");

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("ROTATION_REQUIRED"));
    }

    private void assertAllowed(String method, String path) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest());
        verify(userRepository, never()).findByUsername(any());
        verify(credentialLifecycleService, never()).evaluate(any(), any());
    }

    private MockHttpServletResponse runWithMethod(String method, String path) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    @Test
    void activeAccountPassesWithoutAnyClaimsOrTokenInspection() throws Exception {
        when(userRepository.findByUsername("gated-user")).thenReturn(Optional.of(
                User.builder().id(5L).username("gated-user").accountStatus(AccountStatus.ACTIVE).build()));
        when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenReturn(activeEvaluation());

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest());
    }

    @Test
    void unauthenticatedRequestIsNotThisFiltersConcern() throws Exception {
        SecurityContextHolder.clearContext();

        MockHttpServletResponse response = run("/api/v1/members");

        assertEquals(200, response.getStatus());
        verifyNoInteractions(userRepository, credentialLifecycleService);
    }

    @Test
    void aNonAuthenticatedAuthenticationIsNotThisFiltersConcern() throws Exception {
        Authentication unauthenticated = mock(Authentication.class);
        when(unauthenticated.isAuthenticated()).thenReturn(false);
        SecurityContextHolder.getContext().setAuthentication(unauthenticated);

        MockHttpServletResponse response = run("/api/v1/members");

        assertEquals(200, response.getStatus());
        verifyNoInteractions(userRepository, credentialLifecycleService);
    }

    @Test
    void anAuthenticationWithoutANameIsNotThisFiltersConcern() throws Exception {
        Authentication nameless = mock(Authentication.class);
        when(nameless.isAuthenticated()).thenReturn(true);
        when(nameless.getName()).thenReturn(null);
        SecurityContextHolder.getContext().setAuthentication(nameless);

        MockHttpServletResponse response = run("/api/v1/members");

        assertEquals(200, response.getStatus());
        verifyNoInteractions(userRepository, credentialLifecycleService);
    }

    @Test
    void preflightOptionsRequestsBypassTheGate() throws Exception {
        MockHttpServletResponse response = runWithMethod("OPTIONS", "/api/v1/members");

        assertEquals(200, response.getStatus());
        verifyNoInteractions(userRepository, credentialLifecycleService);
    }

    @Test
    void anUnknownMethodIsNotAllowListed() throws Exception {
        when(userRepository.findByUsername("gated-user")).thenReturn(Optional.of(activeUser()));
        when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenReturn(activeEvaluation());
        MockHttpServletRequest request = new MockHttpServletRequest((String) null, "/api/v1/members");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(200, response.getStatus());
    }

    @Test
    void denialUsesTheCorrelationIdFromTheRequestOrMdcOrAGeneratedValue() throws Exception {
        when(userRepository.findByUsername("gated-user")).thenReturn(Optional.of(activeUser()));
        when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenReturn(gatedEvaluation("PASSWORD"));

        MockHttpServletResponse fromHeader = runWithHeader("corr-header", "/api/v1/members");
        assertEquals("corr-header", fromHeader.getHeader("X-Correlation-ID"));

        MDC.put("correlationId", "corr-mdc");
        try {
            MockHttpServletResponse fromMdc = run("/api/v1/members");
            assertEquals("corr-mdc", fromMdc.getHeader("X-Correlation-ID"));
        } finally {
            MDC.remove("correlationId");
        }

        MockHttpServletResponse generated = run("/api/v1/members");
        assertNotNull(generated.getHeader("X-Correlation-ID"));
        assertTrue(generated.getHeader("X-Correlation-ID").length() >= 32);

        MDC.put("correlationId", "corr-mdc");
        try {
            MockHttpServletResponse blankHeader = runWithHeader("   ", "/api/v1/members");
            assertEquals("corr-mdc", blankHeader.getHeader("X-Correlation-ID"));
        } finally {
            MDC.remove("correlationId");
        }

        MDC.put("correlationId", "   ");
        try {
            MockHttpServletResponse blankMdc = run("/api/v1/members");
            assertTrue(blankMdc.getHeader("X-Correlation-ID").length() >= 32);
        } finally {
            MDC.remove("correlationId");
        }
    }

    private MockHttpServletResponse runWithHeader(String correlationId, String path) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.addHeader("X-Correlation-ID", correlationId);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }
}
