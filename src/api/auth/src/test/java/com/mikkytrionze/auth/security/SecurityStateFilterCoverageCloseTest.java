package com.mikkytrionze.auth.security;

import com.mikkytrionze.auth.common.infrastructure.observability.CredentialMetrics;
import com.mikkytrionze.auth.user.application.service.CredentialAuditService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.auth.user.infrastructure.security.MetricsScrapeAuthFilter;
import com.mikkytrionze.auth.user.infrastructure.security.SecurityStateFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Coverage-close test for {@link SecurityStateFilter}: the machine-scrape identity
 * pass-through branch.
 */
@ExtendWith(MockitoExtension.class)
class SecurityStateFilterCoverageCloseTest {

    @Mock UserRepository userRepository;
    @Mock CredentialLifecycleService credentialLifecycleService;
    @Mock CredentialAuditService credentialAuditService;
    @Mock CredentialMetrics credentialMetrics;

    private SecurityStateFilter filter;

    @BeforeEach
    void setUp() {
        filter = new SecurityStateFilter(userRepository, credentialLifecycleService,
                credentialAuditService, credentialMetrics);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void machineScrapeIdentity_passesThroughWithoutDatabaseLookup() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/prometheus");
        request.setAttribute(MetricsScrapeAuthFilter.AUTHENTICATED_ATTRIBUTE, Boolean.TRUE);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertNotNull(chain.getRequest(),
                "machine scrape identity must pass through to the filter chain");
        verifyNoInteractions(userRepository, credentialLifecycleService,
                credentialAuditService, credentialMetrics);
    }
}
