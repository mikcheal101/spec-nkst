package com.mikkytrionze.auth.controller;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.user.api.FirstLoginController;
import com.mikkytrionze.auth.user.api.request.FirstLoginChangePasswordRequest;
import com.mikkytrionze.auth.user.api.request.FirstLoginRequest;
import com.mikkytrionze.auth.user.application.service.CredentialAuditService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService;
import com.mikkytrionze.auth.user.application.service.PhoneNumberNormalizer;
import com.mikkytrionze.auth.user.application.service.RateLimitService;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.auth.user.domain.service.RefreshTokenService;
import com.mikkytrionze.auth.user.domain.service.UserLookupService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Odin Phase 15 remediation tests for {@code FirstLoginController}.
 *
 * <ul>
 *   <li>T173 (H1) — a locked-row current-password mismatch from the service
 *   surfaces as one {@code auth.rotation.denied} audit row plus the generic
 *   401 wire shape (never a second row, never a leak).</li>
 *   <li>T188 (L1) — the A1 rate-limit principal key is lower-cased so the same
 *   account shares one bucket regardless of presented case.</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class FirstLoginRotationStaleReadTest {

    @Mock UserRepository userRepository;
    @Mock UserLookupService userLookupService;
    @Mock TemporaryCredentialService temporaryCredentialService;
    @Mock CredentialLifecycleService credentialLifecycleService;
    @Mock CredentialAuditService credentialAuditService;
    @Mock PasswordPolicyService passwordPolicyService;
    @Mock PasswordEncoder passwordEncoder;
    @Mock RateLimitService rateLimitService;
    @Mock PhoneNumberNormalizer phoneNumberNormalizer;
    @Mock JwtUtil jwtUtil;
    @Mock RefreshTokenService refreshTokenService;
    @Mock HttpServletRequest httpRequest;

    @InjectMocks
    FirstLoginController controller;

    private User gatedUser() {
        return User.builder().id(1L).username("member").password("temp-hash")
                .accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(true)
                .temporaryPasswordExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS))
                .credentialStateVersion(4L)
                .build();
    }

    @Test
    void staleSnapshotMismatch_recordsExactlyOneDeniedRowAndRethrowsGeneric401() {
        User user = gatedUser();
        when(userRepository.findByUsername("member")).thenReturn(Optional.of(user));
        when(httpRequest.getRemoteAddr()).thenReturn("10.0.0.1");
        when(passwordEncoder.matches("Temp0rary!Pass1", "temp-hash")).thenReturn(true);
        when(passwordPolicyService.validate(eq("Str0ng!Passw0rd9"), eq("Str0ng!Passw0rd9"),
                eq("Temp0rary!Pass1"), any())).thenReturn(List.of());
        // T173: the locked row no longer matches the presented current
        // password (concurrent reprovision won after the snapshot read).
        doThrow(new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials"))
                .when(credentialLifecycleService).rotate(eq(user), eq("Temp0rary!Pass1"),
                        eq("Str0ng!Passw0rd9"), eq(1L), eq("member"));

        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn("member");

        ApiException error = assertThrows(ApiException.class, () -> controller.changePassword(
                new FirstLoginChangePasswordRequest("Temp0rary!Pass1", "Str0ng!Passw0rd9", "Str0ng!Passw0rd9"),
                authentication, httpRequest));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
        assertEquals("INVALID_CREDENTIALS", error.getCode());
        assertEquals("Invalid credentials", error.getMessage());
        verify(credentialAuditService).record(eq("auth.rotation.denied"), eq(1L), eq("DENIED"),
                eq("INVALID_CREDENTIALS"), eq(1L), eq("member"));
        verify(credentialAuditService, never()).record(eq("auth.rotation.success"), any(), any(), any(), anyLong(), any());
    }

    @Test
    void firstLoginRateLimitPrincipal_isLowerCased() {
        when(httpRequest.getRemoteAddr()).thenReturn("10.0.0.1");
        when(userRepository.findByUsername("MixedCaseUser")).thenReturn(Optional.empty());
        when(userRepository.findByUsername("mixedcaseuser")).thenReturn(Optional.empty());

        assertThrows(ApiException.class, () -> controller.firstLogin(
                new FirstLoginRequest("MixedCaseUser", "Temp0rary!Pass123"), httpRequest));

        // T188: "MixedCaseUser" and "mixedcaseuser" must share one bucket.
        verify(rateLimitService).checkRotation(eq("mixedcaseuser"), eq("10.0.0.1"));
        verify(rateLimitService, never()).checkRotation(eq("MixedCaseUser"), anyString());
    }

    @Test
    void concurrentWinner_recordsExactlyOneConflictRow() {
        Authentication authentication = stubGatedRotation();
        doThrow(new ApiException(HttpStatus.CONFLICT, "ROTATION_ALREADY_COMPLETED",
                "Rotation already completed. Sign in with the new password."))
                .when(credentialLifecycleService).rotate(any(), anyString(), anyString(), eq(1L), eq("member"));

        ApiException error = assertThrows(ApiException.class, () -> controller.changePassword(
                new FirstLoginChangePasswordRequest("Temp0rary!Pass1", "Str0ng!Passw0rd9", "Str0ng!Passw0rd9"),
                authentication, httpRequest));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("ROTATION_ALREADY_COMPLETED", error.getCode());
        verify(credentialAuditService).record(eq("auth.rotation.conflict"), eq(1L), eq("DENIED"),
                eq("ROTATION_ALREADY_COMPLETED"), eq(1L), eq("member"));
        verify(credentialAuditService, never()).record(eq("auth.rotation.success"), any(), any(), any(), anyLong(), any());
    }

    @Test
    void nonRequiredRotation_recordsExactlyOneNotRequiredRow() {
        Authentication authentication = stubGatedRotation();
        doThrow(new ApiException(HttpStatus.FORBIDDEN, "ROTATION_NOT_REQUIRED",
                "The account is not required to rotate its credential"))
                .when(credentialLifecycleService).rotate(any(), anyString(), anyString(), eq(1L), eq("member"));

        ApiException error = assertThrows(ApiException.class, () -> controller.changePassword(
                new FirstLoginChangePasswordRequest("Temp0rary!Pass1", "Str0ng!Passw0rd9", "Str0ng!Passw0rd9"),
                authentication, httpRequest));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
        assertEquals("ROTATION_NOT_REQUIRED", error.getCode());
        verify(credentialAuditService).record(eq("auth.rotation.not_required"), eq(1L), eq("DENIED"),
                eq("ROTATION_NOT_REQUIRED"), eq(1L), eq("member"));
        verify(credentialAuditService, never()).record(eq("auth.rotation.success"), any(), any(), any(), anyLong(), any());
    }

    @Test
    void serviceValidationFailure_recordsExactlyOneValidationRow() {
        Authentication authentication = stubGatedRotation();
        doThrow(new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                "The new password does not satisfy the password policy"))
                .when(credentialLifecycleService).rotate(any(), anyString(), anyString(), eq(1L), eq("member"));

        ApiException error = assertThrows(ApiException.class, () -> controller.changePassword(
                new FirstLoginChangePasswordRequest("Temp0rary!Pass1", "Str0ng!Passw0rd9", "Str0ng!Passw0rd9"),
                authentication, httpRequest));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, error.getStatus());
        assertEquals("VALIDATION_FAILED", error.getCode());
        verify(credentialAuditService).record(eq("auth.rotation.validation_failed"), eq(1L), eq("DENIED"),
                eq("VALIDATION_FAILED"), eq(1L), eq("member"));
        verify(credentialAuditService, never()).record(eq("auth.rotation.success"), any(), any(), any(), anyLong(), any());
    }

    private Authentication stubGatedRotation() {
        User user = gatedUser();
        when(userRepository.findByUsername("member")).thenReturn(Optional.of(user));
        when(httpRequest.getRemoteAddr()).thenReturn("10.0.0.1");
        when(passwordEncoder.matches("Temp0rary!Pass1", "temp-hash")).thenReturn(true);
        when(passwordPolicyService.validate(eq("Str0ng!Passw0rd9"), eq("Str0ng!Passw0rd9"),
                eq("Temp0rary!Pass1"), any())).thenReturn(List.of());
        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn("member");
        return authentication;
    }

    @Test
    void lifecycleAuthCodes_neverLeakToTheWire() {
        // The service may surface lifecycle AUTH_* denials (e.g. an expiry
        // that raced the endpoint guard); they must collapse to the generic
        // 401 shape with one denial audit row, never the internal code.
        Authentication authentication = stubGatedRotation();
        doThrow(new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_TEMPORARY_CREDENTIAL_EXPIRED",
                "The temporary credential has expired"))
                .when(credentialLifecycleService).rotate(any(), anyString(), anyString(), eq(1L), eq("member"));

        ApiException error = assertThrows(ApiException.class, () -> controller.changePassword(
                new FirstLoginChangePasswordRequest("Temp0rary!Pass1", "Str0ng!Passw0rd9", "Str0ng!Passw0rd9"),
                authentication, httpRequest));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
        assertEquals("INVALID_CREDENTIALS", error.getCode());
        assertEquals("Invalid credentials", error.getMessage());
        verify(credentialAuditService).record(eq("auth.rotation.denied"), eq(1L), eq("DENIED"),
                eq("AUTH_TEMPORARY_CREDENTIAL_EXPIRED"), eq(1L), eq("member"));
        verify(credentialAuditService, never()).record(eq("auth.rotation.success"), any(), any(), any(), anyLong(), any());
    }

    @Test
    void unknownRotateFailure_propagatesWithoutInventedAuditRow() {
        // Defensive fall-through: a future lifecycle code the endpoint does
        // not recognize must propagate unchanged and must not invent an
        // outcome row for a code it cannot attribute.
        Authentication authentication = stubGatedRotation();
        doThrow(new ApiException(HttpStatus.BAD_GATEWAY, "SOME_FUTURE_CODE", "future"))
                .when(credentialLifecycleService).rotate(any(), anyString(), anyString(), eq(1L), eq("member"));

        ApiException error = assertThrows(ApiException.class, () -> controller.changePassword(
                new FirstLoginChangePasswordRequest("Temp0rary!Pass1", "Str0ng!Passw0rd9", "Str0ng!Passw0rd9"),
                authentication, httpRequest));

        assertEquals("SOME_FUTURE_CODE", error.getCode());
        verify(credentialAuditService, never()).record(eq("auth.rotation.denied"), any(), any(), any(), any(), any());
        verify(credentialAuditService, never()).record(eq("auth.rotation.conflict"), any(), any(), any(), any(), any());
        verify(credentialAuditService, never()).record(eq("auth.rotation.not_required"), any(), any(), any(), any(), any());
        verify(credentialAuditService, never()).record(eq("auth.rotation.validation_failed"), any(), any(), any(), any(), any());
        verify(credentialAuditService, never()).record(eq("auth.rotation.success"), any(), any(), any(), anyLong(), any());
    }
}
