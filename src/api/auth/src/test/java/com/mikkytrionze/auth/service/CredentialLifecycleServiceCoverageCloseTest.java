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
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Coverage-close tests for {@link CredentialLifecycleService}: null-password rotation
 * inputs, the missing-locked-row branch and the unset-expiry evaluation branch.
 */
@ExtendWith(MockitoExtension.class)
class CredentialLifecycleServiceCoverageCloseTest {

    @Mock TemporaryCredentialService temporaryCredentialService;
    @Mock SessionCutoffService sessionCutoffService;
    @Mock CredentialAuditService credentialAuditService;
    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock CredentialMetrics credentialMetrics;

    private CredentialLifecycleService service;

    @BeforeEach
    void setUp() {
        service = new CredentialLifecycleService(temporaryCredentialService,
                sessionCutoffService, credentialAuditService, userRepository, passwordEncoder,
                credentialMetrics, new PasswordPolicyService());
    }

    private User pendingUser() {
        return User.builder().id(1L).username("member").password("hash")
                .accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(true)
                .temporaryPasswordExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS))
                .credentialStateVersion(4L)
                .build();
    }

    @Test
    void rotate_withNullNewPassword_throwsValidationFailed() {
        User user = pendingUser();
        User managed = pendingUser();
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(managed));
        when(passwordEncoder.matches("Temp0rary!Pass1", "hash")).thenReturn(true);

        ApiException error = assertThrows(ApiException.class, () -> service.rotate(
                user, "Temp0rary!Pass1", null, 1L, "member"));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, error.getStatus());
        assertEquals("VALIDATION_FAILED", error.getCode());
    }

    @Test
    void rotate_withNullStoredPassword_skipsSameAsCurrentCheck() {
        User user = pendingUser();
        User managed = pendingUser();
        managed.setPassword(null);
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(managed));
        when(passwordEncoder.matches("Temp0rary!Pass1", null)).thenReturn(true);
        when(passwordEncoder.encode("Str0ng!Passw0rd#9z")).thenReturn("new-hash");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        service.rotate(user, "Temp0rary!Pass1", "Str0ng!Passw0rd#9z", 1L, "member");

        assertEquals("new-hash", managed.getPassword());
        assertFalse(managed.isMustChangePassword());
        assertEquals("new-hash", user.getPassword());
        assertFalse(user.isMustChangePassword());
        verify(sessionCutoffService).cutoffUser(eq(managed),
                eq(CredentialAuditService.CREDENTIAL_ROTATED), eq(1L), eq("member"));
    }

    @Test
    void rotate_withNullUserId_failsClosedAsIneligible() {
        User user = pendingUser();
        user.setId(null);

        ApiException error = assertThrows(ApiException.class, () -> service.rotate(
                user, "Temp0rary!Pass1", "Str0ng!Passw0rd#9z", null, "member"));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
        assertEquals("AUTH_ACCOUNT_NOT_ELIGIBLE", error.getCode());
    }

    @Test
    void rotate_withMissingLockedRow_failsClosedAsIneligible() {
        User user = pendingUser();
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.empty());

        ApiException error = assertThrows(ApiException.class, () -> service.rotate(
                user, "Temp0rary!Pass1", "Str0ng!Passw0rd#9z", 1L, "member"));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
        assertEquals("AUTH_ACCOUNT_NOT_ELIGIBLE", error.getCode());
    }

    @Test
    void evaluate_withPendingCredentialAndNoExpiry_reportsTemporaryNotExpired() {
        User user = pendingUser();
        user.setTemporaryPasswordExpiresAt(null);

        CredentialEvaluation evaluation = service.evaluate(user, Instant.now());

        assertTrue(evaluation.rotationRequired());
        assertFalse(evaluation.expired());
        assertEquals(CredentialState.TEMPORARY, evaluation.credentialState());
        assertTrue(evaluation.onboardingMissing().contains("PASSWORD"));
    }
}
