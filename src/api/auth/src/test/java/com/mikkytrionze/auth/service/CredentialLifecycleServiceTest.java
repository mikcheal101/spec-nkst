package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.infrastructure.observability.CredentialMetrics;
import com.mikkytrionze.auth.user.application.service.CredentialAuditService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialEvaluation;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialState;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService;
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
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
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
    @Mock PasswordPolicyService passwordPolicyService;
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
        // T173: the presented current password must match the locked row.
        when(passwordEncoder.matches(eq("Old!Temp1234"), eq("legacy"))).thenReturn(true);
        when(passwordPolicyService.validate(eq("Str0ng!Passw0rd"), eq("Str0ng!Passw0rd"),
                isNull(), any())).thenReturn(List.of());
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(user));
        // Real T028 guard logic end to end: nested isConsumed/isExpired calls on the
        // mock must also dispatch to real code, otherwise they default to false.
        doCallRealMethod().when(temporaryCredentialService).assertRotationAllowed(any(), any());
        doCallRealMethod().when(temporaryCredentialService).isConsumed(any());
        doCallRealMethod().when(temporaryCredentialService).isExpired(any(), any());
        doCallRealMethod().when(temporaryCredentialService).markConsumed(any(), any());

        service.rotate(user, "Old!Temp1234", "Str0ng!Passw0rd", 9L, "admin");

        assertFalse(user.isMustChangePassword());
        assertEquals("new-hash", user.getPassword());
        assertNotNull(user.getTemporaryCredentialConsumedAt());
        assertEquals(5L, user.getCredentialStateVersion());
        // Snapshot plus locked-row checks plus markConsumed's internal re-validation.
        verify(temporaryCredentialService, times(3)).assertRotationAllowed(eq(user), any());
        verify(temporaryCredentialService).markConsumed(eq(user), any());
        verify(userRepository).save(user);
        verify(sessionCutoffService, times(1)).cutoffUser(user, "CREDENTIAL_ROTATED", 9L, "admin");
        verifyNoMoreInteractions(sessionCutoffService);
        // T100 (FR-016/FR-017): decided cardinality — the service writes zero
        // rotation-outcome rows and exactly one AUTH_SESSION_CUTOFF revocation
        // row; the caller owns the single auth.rotation.success outcome row
        // (2 rows total end to end). Suppressing the cutoff is forbidden.
        verifyNoInteractions(credentialAuditService);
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

            ApiException error = assertThrows(ApiException.class,
                    () -> service.rotate(user, "Temp0rary!Pass1", "Str0ng!Passw0rd", 9L, "admin"));
            assertEquals("AUTH_ACCOUNT_NOT_ELIGIBLE", error.getCode());
        }

        // T084 (FR-016/FR-017): no service-level rotation-outcome row; the
        // caller owns the single auth.rotation.denied row.
        verifyNoInteractions(credentialAuditService);
        verifyNoInteractions(passwordEncoder, sessionCutoffService);
        verify(userRepository, never()).save(any());
        verify(userRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void expiredTemporaryCredentialCannotRotate() {
        User user = User.builder().id(1L).username("u").password("legacy")
                .mustChangePassword(true)
                .temporaryPasswordExpiresAt(Instant.now().minusSeconds(1))
                .build();

        ApiException error = assertThrows(ApiException.class,
                () -> service.rotate(user, "Temp0rary!Pass1", "Str0ng!Passw0rd", 9L, "admin"));

        assertEquals("AUTH_TEMPORARY_CREDENTIAL_EXPIRED", error.getCode());
        // T084 (FR-016/FR-017): no service-level rotation-outcome row; the
        // caller owns the single auth.rotation.denied row.
        verifyNoInteractions(credentialAuditService);
        verifyNoInteractions(passwordEncoder, sessionCutoffService);
        verify(userRepository, never()).save(any());
        verify(userRepository, never()).findByIdForUpdate(any());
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
        doCallRealMethod().when(temporaryCredentialService).assertRotationAllowed(any(), any());
        doCallRealMethod().when(temporaryCredentialService).isConsumed(any());
        User user = User.builder().id(1L).username("u").accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(false)
                .build();

        ApiException error = assertThrows(ApiException.class,
                () -> service.rotate(user, "Temp0rary!Pass1", "Str0ng!Passw0rd", 9L, "admin"));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
        assertEquals("ROTATION_NOT_REQUIRED", error.getCode());
        // T084 (FR-016/FR-017): no service-level rotation-outcome row; the
        // caller owns the single auth.rotation.not_required row.
        verifyNoInteractions(credentialAuditService);
        verifyNoInteractions(passwordEncoder, sessionCutoffService);
        verify(userRepository, never()).save(any());
        verify(userRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void alreadyConsumedRotationFailsClosedWith409AndAudit() {
        doCallRealMethod().when(temporaryCredentialService).assertRotationAllowed(any(), any());
        doCallRealMethod().when(temporaryCredentialService).isConsumed(any());
        User user = User.builder().id(1L).username("u").accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(false)
                .temporaryCredentialConsumedAt(Instant.now().minusSeconds(60))
                .credentialStateVersion(5L)
                .build();

        ApiException error = assertThrows(ApiException.class,
                () -> service.rotate(user, "Temp0rary!Pass1", "Str0ng!Passw0rd", 9L, "admin"));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("ROTATION_ALREADY_COMPLETED", error.getCode());
        assertEquals(5L, user.getCredentialStateVersion());
        // T084 (FR-016/FR-017): no service-level rotation-outcome row; the
        // caller owns the single auth.rotation.conflict row.
        verifyNoInteractions(credentialAuditService);
        verifyNoInteractions(passwordEncoder, sessionCutoffService);
        verify(userRepository, never()).save(any());
        verify(userRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void staleSnapshotLoserIsRejectedAfterWinnerConsumed() {
        doCallRealMethod().when(temporaryCredentialService).assertRotationAllowed(any(), any());
        doCallRealMethod().when(temporaryCredentialService).isConsumed(any());
        doCallRealMethod().when(temporaryCredentialService).isExpired(any(), any());
        User snapshot = User.builder().id(1L).username("u").password("temp-hash")
                .accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(true)
                .temporaryPasswordExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS))
                .credentialStateVersion(4L)
                .build();
        User winner = User.builder().id(1L).username("u").password("winner-hash")
                .accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(false)
                .temporaryCredentialConsumedAt(Instant.now())
                .credentialStateVersion(5L)
                .build();
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(winner));

        ApiException error = assertThrows(ApiException.class,
                () -> service.rotate(snapshot, "Temp0rary!Pass1", "Str0ng!Passw0rd", 9L, "admin"));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("ROTATION_ALREADY_COMPLETED", error.getCode());
        assertTrue(snapshot.isMustChangePassword(),
                "loser must stay gated on rotation after the failed attempt");
        // T084 (FR-016/FR-017): no service-level rotation-outcome row; the
        // caller owns the single auth.rotation.conflict row.
        verifyNoInteractions(credentialAuditService);
        verifyNoInteractions(passwordEncoder, sessionCutoffService);
        verify(userRepository, never()).save(any());
    }

    @Test
    void weakReplacementKeepsGateActiveAndAudits() {
        User user = User.builder().id(1L).username("u").password("temp-hash")
                .accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(true)
                .temporaryPasswordExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS))
                .credentialStateVersion(4L)
                .build();
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(user));
        // T173: the locked-row current-password check runs before policy
        // validation, so the presented current password must match here.
        when(passwordEncoder.matches(eq("Temp0rary!Pass1"), eq("temp-hash"))).thenReturn(true);
        when(passwordPolicyService.validate(eq("short1!A"), eq("short1!A"), isNull(), any()))
                .thenReturn(List.of("TOO_SHORT"));

        ApiException error = assertThrows(ApiException.class,
                () -> service.rotate(user, "Temp0rary!Pass1", "short1!A", 9L, "admin"));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, error.getStatus());
        assertEquals("VALIDATION_FAILED", error.getCode());
        assertTrue(user.isMustChangePassword());
        assertNull(user.getTemporaryCredentialConsumedAt());
        assertEquals(4L, user.getCredentialStateVersion());
        // T084 (FR-016/FR-017): no service-level rotation-outcome row; the
        // caller owns the single auth.rotation.validation_failed row.
        verifyNoInteractions(credentialAuditService);
        verify(userRepository, never()).save(any());
        verifyNoInteractions(sessionCutoffService);
    }

    @Test
    void reuseOfTemporaryPasswordIsRejected() {
        User user = User.builder().id(1L).username("u").password("temp-hash")
                .accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(true)
                .temporaryPasswordExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS))
                .credentialStateVersion(4L)
                .build();
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(user));
        when(passwordPolicyService.validate(eq("Temp0rary!Pass1"), eq("Temp0rary!Pass1"),
                isNull(), any())).thenReturn(List.of());
        when(passwordEncoder.matches("Temp0rary!Pass1", "temp-hash")).thenReturn(true);

        ApiException error = assertThrows(ApiException.class,
                () -> service.rotate(user, "Temp0rary!Pass1", "Temp0rary!Pass1", 9L, "admin"));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, error.getStatus());
        assertEquals("VALIDATION_FAILED", error.getCode());
        assertTrue(String.valueOf(error.getDetails().get("violations")).contains("SAME_AS_CURRENT"));
        assertTrue(user.isMustChangePassword());
        assertNull(user.getTemporaryCredentialConsumedAt());
        // T084 (FR-016/FR-017): no service-level rotation-outcome row; the
        // caller owns the single auth.rotation.validation_failed row.
        verifyNoInteractions(credentialAuditService);
        verify(userRepository, never()).save(any());
        verifyNoInteractions(sessionCutoffService);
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

    @Test
    void staleCredentialAfterReprovisionIsRejectedOnLockedRow() {
        // T173 (019; Odin H1) — the snapshot still shows the superseded
        // temporary hash, but a concurrent reprovision replaced it (gate still
        // armed) before the locked reload. The snapshot comparison alone would
        // pass; the locked-row re-check must fail closed with 401 and mutate
        // nothing.
        doCallRealMethod().when(temporaryCredentialService).assertRotationAllowed(any(), any());
        doCallRealMethod().when(temporaryCredentialService).isConsumed(any());
        doCallRealMethod().when(temporaryCredentialService).isExpired(any(), any());
        User snapshot = User.builder().id(1L).username("u").password("temp-hash")
                .accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(true)
                .temporaryPasswordExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS))
                .credentialStateVersion(4L)
                .build();
        User reprovisioned = User.builder().id(1L).username("u").password("fresh-hash")
                .accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(true)
                .temporaryPasswordExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS))
                .credentialStateVersion(5L)
                .build();
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(reprovisioned));
        // The presented password matches the stale snapshot only; the service
        // re-checks it against the locked row (fresh-hash) and must fail.
        when(passwordEncoder.matches(eq("Temp0rary!Pass1"), eq("fresh-hash"))).thenReturn(false);

        ApiException error = assertThrows(ApiException.class,
                () -> service.rotate(snapshot, "Temp0rary!Pass1", "Str0ng!Passw0rd9", 9L, "admin"));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
        assertEquals("INVALID_CREDENTIALS", error.getCode());
        assertEquals("Invalid credentials", error.getMessage());
        assertTrue(snapshot.isMustChangePassword(),
                "loser must stay gated on rotation after the failed attempt");
        assertNull(snapshot.getTemporaryCredentialConsumedAt());
        assertEquals(4L, snapshot.getCredentialStateVersion());
        verify(userRepository, never()).save(any());
        verify(passwordEncoder, never()).encode(any());
        // T100 (FR-016/FR-017): no service-level rotation-outcome row; the
        // caller records the single auth.rotation.denied row.
        verifyNoInteractions(credentialAuditService, sessionCutoffService);
    }
}
