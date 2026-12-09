package com.mikkytrionze.churchmanagement.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;

import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.audit.AuditLogRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Response-domain branches of {@link TierSecurityEntryPoint}: the 401
 * envelope with echoed/generated correlation ids and the profile-path
 * envelope. Audit branches live in {@link TierSecurityEntryPointAuditBranchTest}.
 */
@ExtendWith(MockitoExtension.class)
class TierSecurityEntryPointBranchTest {

    @Mock private ObjectProvider<AuditLogRepository> auditLogs;
    @Mock private ObjectProvider<PlatformTransactionManager> transactionManagers;
    @Mock private ObjectProvider<MemberRepository> members;
    @Mock private AuditLogRepository auditLogRepository;

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    private TierSecurityEntryPoint entryPoint() {
        return new TierSecurityEntryPoint(
                new TierBlockedAttemptAuditWriter(auditLogs, transactionManagers, members));
    }

    private MockHttpServletRequest request(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", uri);
        request.setRequestURI(uri);
        return request;
    }

    @Test
    void plainPathReturnsAuthEnvelopeWithGeneratedCorrelation() throws Exception {
        MockHttpServletRequest request = request("/api/v1/members/5");
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint().commence(request, response, new BadCredentialsException("bad"));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("X-Correlation-ID")).isNotBlank();
        assertThat(response.getContentAsString()).contains("AUTH_UNAUTHORIZED");
        assertThat(MDC.get("correlationId")).isNull();
    }

    @Test
    void nonTierPathSkipsAudit() throws Exception {
        MockHttpServletRequest request = request("/api/v1/members/5");
        request.addHeader("X-Correlation-ID", "cid-plain");
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint().commence(request, response, new BadCredentialsException("bad"));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("X-Correlation-ID")).isEqualTo("cid-plain");
        assertThat(response.getContentAsString()).contains("cid-plain");
    }

    @Test
    void profilePathUsesProfileEnvelope() throws Exception {
        MockHttpServletRequest request = request("/api/v1/members/me/profile");
        request.addHeader("X-Correlation-ID", "cid-profile");
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint().commence(request, response, new BadCredentialsException("bad"));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("X-Correlation-ID")).isEqualTo("cid-profile");
        assertThat(response.getContentAsString()).contains("UNAUTHENTICATED");
    }

    @Test
    void nullRequestUriDeniesWithoutTierLookup() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/members/5/tier-suspend");
        request.setRequestURI(null);
        request.addHeader("X-Correlation-ID", "cid-null-uri");
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint().commence(request, response, new BadCredentialsException("bad"));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("AUTH_UNAUTHORIZED");
        verify(auditLogRepository, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void mdcCorrelationIsReused() throws Exception {
        MDC.put("correlationId", "mdc-tier");
        MockHttpServletRequest request = request("/api/v1/churches");
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint().commence(request, response, new BadCredentialsException("bad"));

        assertThat(response.getHeader("X-Correlation-ID")).isEqualTo("mdc-tier");
    }

    @Test
    void blankHeaderAndBlankMdcRegenerate() throws Exception {
        MDC.put("correlationId", "   ");
        MockHttpServletRequest request = request("/api/v1/churches");
        request.addHeader("X-Correlation-ID", "   ");
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint().commence(request, response, new BadCredentialsException("bad"));

        assertThat(response.getHeader("X-Correlation-ID")).isNotBlank();
    }
}
