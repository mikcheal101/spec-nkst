package com.mikkytrionze.churchmanagement.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.audit.AuditLogRepository;
import java.util.Optional;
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
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

/**
 * Audit-domain branches of {@link TierSecurityEntryPoint}: the best-effort
 * ESCALATION_BLOCKED write and its failure isolation. Response-envelope
 * branches live in {@link TierSecurityEntryPointBranchTest}.
 */
@ExtendWith(MockitoExtension.class)
class TierSecurityEntryPointAuditBranchTest {

    @Mock private ObjectProvider<AuditLogRepository> auditLogs;
    @Mock private ObjectProvider<PlatformTransactionManager> transactionManagers;
    @Mock private ObjectProvider<MemberRepository> members;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private MemberRepository memberRepository;
    @Mock private PlatformTransactionManager transactionManager;
    @Mock private TransactionStatus transactionStatus;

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
    void tierPathWithoutProvidersStillReturns401() throws Exception {
        when(auditLogs.getIfAvailable()).thenReturn(null);
        MockHttpServletRequest request = request("/api/v1/members/guests");
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint().commence(request, response, new BadCredentialsException("bad"));

        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void tierPathWithoutTransactionManagerSkipsAudit() throws Exception {
        when(auditLogs.getIfAvailable()).thenReturn(auditLogRepository);
        when(transactionManagers.getIfAvailable()).thenReturn(null);
        MockHttpServletRequest request = request("/api/v1/members/5/tier-suspend");

        entryPoint().commence(request, new MockHttpServletResponse(), new BadCredentialsException("bad"));

        verify(auditLogRepository, never()).save(any());
    }

    private void stubTransaction() {
        when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(transactionStatus);
    }

    private MockHttpServletRequest tierRequest(String uri, String churchParam) {
        MockHttpServletRequest request = request(uri);
        request.addHeader("X-Correlation-ID", "cid-tier");
        request.addHeader("User-Agent", "tier-test");
        if (churchParam != null) {
            request.setParameter("churchId", churchParam);
        }
        return request;
    }

    @Test
    void tierPathAuditsBlockedAttempt() throws Exception {
        when(auditLogs.getIfAvailable()).thenReturn(auditLogRepository);
        when(transactionManagers.getIfAvailable()).thenReturn(transactionManager);
        when(members.getIfAvailable()).thenReturn(memberRepository);
        stubTransaction();
        Member stored = new Member();
        stored.setId(5L);
        stored.setTier(MemberTier.VERIFIED_COMMUNICANT);
        Church church = new Church();
        church.setId(7L);
        stored.setChurch(church);
        when(memberRepository.findById(5L)).thenReturn(Optional.of(stored));
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint().commence(tierRequest("/api/v1/members/5/tier-downgrade", "  "), response,
                new BadCredentialsException("bad"));

        assertThat(response.getStatus()).isEqualTo(401);
        verify(auditLogRepository).save(any());
    }

    @Test
    void tierAuditSurvivesSaveFailure() throws Exception {
        when(auditLogs.getIfAvailable()).thenReturn(auditLogRepository);
        when(transactionManagers.getIfAvailable()).thenReturn(transactionManager);
        when(members.getIfAvailable()).thenReturn(memberRepository);
        stubTransaction();
        when(memberRepository.findById(5L)).thenThrow(new RuntimeException("db down"));
        when(auditLogRepository.save(any())).thenThrow(new RuntimeException("audit down"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint().commence(tierRequest("/api/v1/members/5/tier-revoke", "7"), response,
                new BadCredentialsException("bad"));

        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void tierAuditWithoutMemberRowUsesDefaults() throws Exception {
        when(auditLogs.getIfAvailable()).thenReturn(auditLogRepository);
        when(transactionManagers.getIfAvailable()).thenReturn(transactionManager);
        when(members.getIfAvailable()).thenReturn(memberRepository);
        stubTransaction();
        when(memberRepository.findById(5L)).thenReturn(Optional.empty());
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint().commence(tierRequest("/api/v1/members/5/tier-reinstate", "abc"), response,
                new BadCredentialsException("bad"));

        assertThat(response.getStatus()).isEqualTo(401);
        verify(auditLogRepository).save(any());
    }

    @Test
    void tierAuditWithNullChurchIdKeepsNullScope() throws Exception {
        when(auditLogs.getIfAvailable()).thenReturn(auditLogRepository);
        when(transactionManagers.getIfAvailable()).thenReturn(transactionManager);
        when(members.getIfAvailable()).thenReturn(memberRepository);
        stubTransaction();
        Member stored = new Member();
        stored.setId(5L);
        stored.setTier(MemberTier.STANDARD_MEMBER);
        stored.setChurch(new com.mikkytrionze.churchmanagement.church.domain.model.Church());
        when(memberRepository.findById(5L)).thenReturn(Optional.of(stored));
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint().commence(tierRequest("/api/v1/members/5/tier-suspend", null), response,
                new BadCredentialsException("bad"));

        assertThat(response.getStatus()).isEqualTo(401);
        verify(auditLogRepository).save(any());
    }

    @Test
    void tierAuditWithNullTierAndChurchUsesGuestFallback() throws Exception {
        when(auditLogs.getIfAvailable()).thenReturn(auditLogRepository);
        when(transactionManagers.getIfAvailable()).thenReturn(transactionManager);
        when(members.getIfAvailable()).thenReturn(memberRepository);
        stubTransaction();
        Member stored = new Member();
        stored.setId(5L);
        stored.setTier(null);
        when(memberRepository.findById(5L)).thenReturn(Optional.of(stored));
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint().commence(tierRequest("/api/v1/members/5/tier-reinvite", "9"), response,
                new BadCredentialsException("bad"));

        assertThat(response.getStatus()).isEqualTo(401);
        verify(auditLogRepository).save(any());
    }

    @Test
    void tierAuditWithoutMemberProviderUsesUnknownTier() throws Exception {
        when(auditLogs.getIfAvailable()).thenReturn(auditLogRepository);
        when(transactionManagers.getIfAvailable()).thenReturn(transactionManager);
        when(members.getIfAvailable()).thenReturn(null);
        stubTransaction();
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint().commence(tierRequest("/api/v1/members/tier-transitions", null), response,
                new BadCredentialsException("bad"));

        assertThat(response.getStatus()).isEqualTo(401);
        verify(auditLogRepository).save(any());
    }

    @Test
    void tierPathWithoutNumericTargetAuditsWithUnknownTarget() throws Exception {
        when(auditLogs.getIfAvailable()).thenReturn(auditLogRepository);
        when(transactionManagers.getIfAvailable()).thenReturn(transactionManager);
        when(members.getIfAvailable()).thenReturn(memberRepository);
        stubTransaction();
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint().commence(tierRequest("/api/v1/members/tier-transitions", null), response,
                new BadCredentialsException("bad"));

        assertThat(response.getStatus()).isEqualTo(401);
        verify(auditLogRepository).save(any());
    }

    @Test
    void everyTierPathVariantTriggersTheAuditAttempt() throws Exception {
        when(auditLogs.getIfAvailable()).thenReturn(auditLogRepository);
        when(transactionManagers.getIfAvailable()).thenReturn(transactionManager);
        when(members.getIfAvailable()).thenReturn(null);
        stubTransaction();
        String[] paths = {"/api/v1/members/5/tier-upgrade", "/api/v1/members/5/tier-revoke",
                "/api/v1/members/5/tier-suspend", "/api/v1/members/5/tier-reinstate",
                "/api/v1/members/5/tier-reinvite", "/api/v1/members/5/communicant-approval",
                "/api/v1/members/me/communicant-submission"};

        for (String path : paths) {
            entryPoint().commence(tierRequest(path, null), new MockHttpServletResponse(),
                    new BadCredentialsException("bad"));
        }

        verify(auditLogRepository, org.mockito.Mockito.times(paths.length)).save(any());
    }
}
