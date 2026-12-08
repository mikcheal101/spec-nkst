package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.user.application.service.PasswordPolicyService;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService.PasswordIdentity;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService.TemporaryCredential;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * T179 (019; Odin M2) — split credential TTLs: member credentials live 7 days
 * (R-02; 019 onboarding), admin/governance credentials live 30 days. Each
 * issuance path must derive expiry from its own window.
 */
@ExtendWith(MockitoExtension.class)
class TemporaryCredentialTtlSplitTest {

    private static final PasswordIdentity IDENTITY =
            new PasswordIdentity("member-user", null, null, null);

    @Mock
    PasswordEncoder passwordEncoder;

    private TemporaryCredentialService service() {
        when(passwordEncoder.encode(anyString())).thenAnswer(inv -> "hashed-" + inv.getArgument(0));
        return new TemporaryCredentialService(new PasswordPolicyService(), passwordEncoder, 7, 30);
    }

    @Test
    void memberIssuance_expiresInSevenDays() {
        TemporaryCredentialService service = service();

        TemporaryCredential credential = service.issue(IDENTITY);

        assertEquals(7, service.getTtlDays());
        assertEquals(credential.issuedAt().plus(7, ChronoUnit.DAYS), credential.expiresAt());
    }

    @Test
    void governanceIssuance_expiresInThirtyDays() {
        TemporaryCredentialService service = service();

        TemporaryCredential credential = service.issueGovernance(IDENTITY);

        assertEquals(30, service.getGovernanceTtlDays());
        assertEquals(credential.issuedAt().plus(30, ChronoUnit.DAYS), credential.expiresAt());
    }

    @Test
    void reissue_opensAFreshMemberWindow() {
        TemporaryCredentialService service = service();

        TemporaryCredential credential = service.reissue(IDENTITY);

        assertEquals(credential.issuedAt().plus(7, ChronoUnit.DAYS), credential.expiresAt());
    }
}
