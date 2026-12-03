package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.infrastructure.observability.CredentialMetrics;
import com.mikkytrionze.auth.user.application.service.CredentialAuditService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialEvaluation;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialState;
import com.mikkytrionze.auth.user.application.service.SessionCutoffService;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService.TemporaryCredential;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CredentialLifecycleServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-02T10:00:00Z");

    @Mock TemporaryCredentialService temporaryCredentialService;
    @Mock SessionCutoffService sessionCutoffService;
    @Mock CredentialAuditService credentialAuditService;
    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock CredentialMetrics credentialMetrics;
    @InjectMocks CredentialLifecycleService service;

    private TemporaryCredential credential() {
        return new TemporaryCredential("Plain!Passw0rd", "hashed-temp",
                NOW, NOW.plus(30, ChronoUnit.DAYS));
    }

    @Test
    void issuanceSetsRotationRequiredAndAuditsOnce() {
        User user = User.builder().id(1L).username("0240000001").password("legacy").build();
        when(temporaryCredentialService.issue(any())).thenReturn(credential());

        service.issue(user, 9L, "admin", "MEMBER_CREATE");

        assertTrue(user.isMustChangePassword());
        assertEquals("hashed-temp", user.getPassword());
        assertEquals(NOW, user.getPasswordIssuedAt());
        assertEquals(NOW.plus(30, ChronoUnit.DAYS), user.getTemporaryPasswordExpiresAt());
        assertNull(user.getTemporaryCredentialConsumedAt());
        assertEquals(1L, user.getCredentialStateVersion());
        verify(userRepository).save(user);
        verify(credentialAuditService).record("CREDENTIAL_ISSUED", 1L, "SUCCESS",
                "MEMBER_CREATE", 9L, "admin");
    }

    @Test
    void successfulRotationClearsGateIncrementsEpochConsumesTemporaryAndRevokesSessions() {
        User user = User.builder().id(1L).username("u").password("legacy")
                .mustChangePassword(true)
                .temporaryPasswordExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS))
                .credentialStateVersion(4L)
                .build();
        when(passwordEncoder.encode("Str0ng!Passw0rd")).thenReturn("new-hash");

        service.rotate(user, "Str0ng!Passw0rd", 9L, "admin");

        assertFalse(user.isMustChangePassword());
        assertEquals("new-hash", user.getPassword());
        assertNotNull(user.getTemporaryCredentialConsumedAt());
        assertEquals(5L, user.getCredentialStateVersion());
        verify(userRepository).save(user);
        verify(sessionCutoffService).cutoffUser(user, "CREDENTIAL_ROTATED", 9L, "admin");
        verify(credentialAuditService).record(eq("CREDENTIAL_ROTATED"), eq(1L), eq("SUCCESS"),
                isNull(), eq(9L), eq("admin"));
    }

    @Test
    void expiryProducesExpiredStateAndOnboardingGate() {
        User user = User.builder()
                .mustChangePassword(true)
                .temporaryPasswordExpiresAt(NOW.minus(1, ChronoUnit.SECONDS))
                .build();

        CredentialEvaluation evaluation = service.evaluate(user, NOW);

        assertEquals(CredentialState.EXPIRED, evaluation.credentialState());
        assertTrue(evaluation.expired());
        assertTrue(evaluation.rotationRequired());
        assertTrue(evaluation.onboardingRequired());
        assertEquals(List.of("PASSWORD"), evaluation.onboardingMissing());
    }

    @Test
    void resetReentersRotationRequiredWithANewThirtyDayExpiry() {
        User user = User.builder().id(1L).username("u").password("legacy")
                .mustChangePassword(false)
                .credentialStateVersion(2L)
                .build();
        when(temporaryCredentialService.issue(any())).thenReturn(credential());

        service.reset(user, 9L, "admin", "ADMIN_RESET");

        assertTrue(user.isMustChangePassword());
        assertEquals("hashed-temp", user.getPassword());
        assertEquals(NOW.plus(30, ChronoUnit.DAYS), user.getTemporaryPasswordExpiresAt());
        assertEquals(3L, user.getCredentialStateVersion());
        verify(sessionCutoffService).cutoffUser(user, "CREDENTIAL_RESET", 9L, "admin");
        verify(credentialAuditService).record("CREDENTIAL_RESET", 1L, "SUCCESS",
                "ADMIN_RESET", 9L, "admin");
    }

    @Test
    void disabledAndSuspendedAccountsCannotRotate() {
        for (AccountStatus status : List.of(AccountStatus.DISABLED, AccountStatus.SUSPENDED,
                AccountStatus.LOCKED, AccountStatus.DELETED)) {
            User user = User.builder().id(1L).username("u").password("legacy")
                    .accountStatus(status)
                    .mustChangePassword(true)
                    .temporaryPasswordExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS))
                    .build();

            assertThrows(ApiException.class, () -> service.rotate(user, "Str0ng!Passw0rd", 9L, "admin"));
        }

        verifyNoInteractions(passwordEncoder, sessionCutoffService, credentialAuditService);
        verify(userRepository, never()).save(any());
    }

    @Test
    void expiredTemporaryCredentialCannotRotate() {
        User user = User.builder().id(1L).username("u").password("legacy")
                .mustChangePassword(true)
                .temporaryPasswordExpiresAt(Instant.now().minusSeconds(1))
                .build();

        ApiException error = assertThrows(ApiException.class,
                () -> service.rotate(user, "Str0ng!Passw0rd", 9L, "admin"));

        assertEquals("AUTH_TEMPORARY_CREDENTIAL_EXPIRED", error.getCode());
        verifyNoInteractions(passwordEncoder, sessionCutoffService, credentialAuditService);
    }

    @Test
    void aFailedIssuanceRecordsAFailureMetricAndRethrows() {
        User user = User.builder().id(1L).username("u").build();
        when(temporaryCredentialService.issue(any())).thenThrow(new IllegalStateException("unavailable"));

        assertThrows(IllegalStateException.class,
                () -> service.issue(user, 9L, "admin", "MEMBER_CREATE"));

        verify(credentialMetrics).provisioningFailure("ISSUE");
        verify(credentialMetrics).provisioningLatency(any());
        verify(userRepository, never()).save(any());
    }

    @Test
    void aFailedResetRecordsAFailureMetricAndRethrows() {
        User user = User.builder().id(1L).username("u").build();
        when(temporaryCredentialService.issue(any())).thenThrow(new IllegalStateException("unavailable"));

        assertThrows(IllegalStateException.class,
                () -> service.reset(user, 9L, "admin", "ADMIN_RESET"));

        verify(credentialMetrics).provisioningFailure("RESET");
        verify(credentialMetrics).provisioningLatency(any());
        verify(userRepository, never()).save(any());
    }

    @Test
    void rotationIsRejectedWhenTheAccountIsNotGated() {
        User user = User.builder().id(1L).username("u").accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(false)
                .build();

        ApiException error = assertThrows(ApiException.class,
                () -> service.rotate(user, "Str0ng!Passw0rd", 9L, "admin"));

        assertEquals("AUTH_SECURITY_STATE_REQUIRED", error.getCode());
        verifyNoInteractions(passwordEncoder, sessionCutoffService);
        verify(userRepository, never()).save(any());
    }

    @Test
    void aRotationRequirementWithoutAnExpiryIsNotExpired() {
        User user = User.builder().mustChangePassword(true).build();

        CredentialEvaluation evaluation = service.evaluate(user, NOW);

        assertTrue(evaluation.rotationRequired());
        assertFalse(evaluation.expired());
        assertEquals(CredentialState.TEMPORARY, evaluation.credentialState());
    }

    @Test
    void profileIncompletenessIsIndependentOfPasswordRotation() {
        User user = User.builder().profileRequired(true)
                .fullName("Ada").email(null).phoneNumber("08012345678").build();

        CredentialEvaluation evaluation = service.evaluate(user, NOW);

        assertFalse(evaluation.rotationRequired());
        assertTrue(evaluation.profileIncomplete());
        assertTrue(evaluation.onboardingRequired());
        assertEquals(List.of("PROFILE"), evaluation.onboardingMissing());
    }

    @Test
    void anyBlankGatedProfileFieldMakesTheProfileIncomplete() {
        for (User user : List.of(
                User.builder().profileRequired(true).email("a@b.co").phoneNumber("080").build(),
                User.builder().profileRequired(true).fullName("Ada").phoneNumber("080").build(),
                User.builder().profileRequired(true).fullName("Ada").email("a@b.co").build())) {
            assertTrue(service.evaluate(user, NOW).profileIncomplete());
        }
    }

    @Test
    void whitespaceProfileFieldsAreTreatedAsBlank() {
        User user = User.builder().profileRequired(true)
                .fullName("  ").email("a@b.co").phoneNumber("080").build();

        assertTrue(service.evaluate(user, NOW).profileIncomplete());
    }

    @Test
    void aNullUserIsNotEligibleToAuthenticate() {
        ApiException error = assertThrows(ApiException.class,
                () -> service.assertCanAuthenticate(null, NOW));

        assertEquals("AUTH_ACCOUNT_NOT_ELIGIBLE", error.getCode());
        verifyNoInteractions(credentialMetrics);
    }
}
