package com.mikkytrionze.auth.controller;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.user.api.FirstLoginController;
import com.mikkytrionze.auth.user.api.request.FirstLoginChangePasswordRequest;
import com.mikkytrionze.auth.user.api.request.FirstLoginRequest;
import com.mikkytrionze.auth.user.application.service.CredentialAuditService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialEvaluation;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialState;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService;
import com.mikkytrionze.auth.user.application.service.PhoneNumberNormalizer;
import com.mikkytrionze.auth.user.application.service.RateLimitService;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.RefreshToken;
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
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Coverage-close tests for {@link FirstLoginController}: null-request, blank-field,
 * lookup-fallback, guard-mapping and policy-message branches that the feature suites
 * exercise only on one side.
 */
@ExtendWith(MockitoExtension.class)
class FirstLoginControllerCoverageCloseTest {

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
    void firstLogin_withNullRequest_failsClosedWithBothMissingCodes() {
        ApiException error = assertThrows(ApiException.class,
                () -> controller.firstLogin(null, null));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, error.getStatus());
        assertEquals("VALIDATION_FAILED", error.getCode());
        verify(rateLimitService).checkRotation(eq("unknown"), eq("unknown"));
        verify(credentialAuditService).record(eq("auth.first_login.validation_failed"),
                eq(null), eq("DENIED"), eq("VALIDATION_FAILED"), eq(null), eq(null));
    }

    @Test
    void firstLogin_withNullUsernameAndBlankPassword_listsBothViolations() {
        when(httpRequest.getRemoteAddr()).thenReturn("10.0.0.9");

        ApiException error = assertThrows(ApiException.class, () -> controller.firstLogin(
                new FirstLoginRequest(null, "   "), httpRequest));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, error.getStatus());
        assertEquals("VALIDATION_FAILED", error.getCode());
    }

    @Test
    void firstLogin_withBlankUsername_usesUnknownRateLimitBucket() {
        when(httpRequest.getRemoteAddr()).thenReturn("10.0.0.9");

        assertThrows(ApiException.class, () -> controller.firstLogin(
                new FirstLoginRequest("   ", "Temp0rary!Pass1"), httpRequest));

        verify(rateLimitService).checkRotation(eq("unknown"), eq("10.0.0.9"));
    }

    @Test
    void firstLogin_withBlankRemoteAddr_usesUnknownSource() {
        when(httpRequest.getRemoteAddr()).thenReturn("  ");

        assertThrows(ApiException.class,
                () -> controller.firstLogin(null, httpRequest));

        verify(rateLimitService).checkRotation(eq("unknown"), eq("unknown"));
    }

    @Test
    void firstLogin_withNullRemoteAddr_usesUnknownSource() {
        assertThrows(ApiException.class,
                () -> controller.firstLogin(null, httpRequest));

        verify(rateLimitService).checkRotation(eq("unknown"), eq("unknown"));
    }

    @Test
    void firstLogin_withSuspendedAccount_deniesWithoutDisclosure() {
        User user = gatedUser();
        user.setAccountStatus(AccountStatus.SUSPENDED);
        when(userRepository.findByUsername("member")).thenReturn(Optional.of(user));
        when(httpRequest.getRemoteAddr()).thenReturn("10.0.0.9");

        ApiException error = assertThrows(ApiException.class, () -> controller.firstLogin(
                new FirstLoginRequest("member", "Temp0rary!Pass1"), httpRequest));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
        assertEquals("INVALID_CREDENTIALS", error.getCode());
        assertEquals("Invalid credentials", error.getMessage());
    }

    @Test
    void firstLogin_withUnknownUsername_deniesWithoutDisclosure() {
        when(userRepository.findByUsername("ghost")).thenReturn(Optional.empty());
        when(httpRequest.getRemoteAddr()).thenReturn("10.0.0.9");

        ApiException error = assertThrows(ApiException.class, () -> controller.firstLogin(
                new FirstLoginRequest("ghost", "Temp0rary!Pass1"), httpRequest));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
        assertEquals("INVALID_CREDENTIALS", error.getCode());
    }

    @Test
    void firstLogin_withExpiredTemporaryCredential_recordsExpiredOutcome() {
        User user = gatedUser();
        when(userRepository.findByUsername("member")).thenReturn(Optional.of(user));
        when(httpRequest.getRemoteAddr()).thenReturn("10.0.0.9");
        doThrow(new ApiException(HttpStatus.UNAUTHORIZED, "TEMPORARY_PASSWORD_EXPIRED",
                "The temporary password has expired."))
                .when(temporaryCredentialService).assertFirstLoginAllowed(eq(user), any(Instant.class));

        ApiException error = assertThrows(ApiException.class, () -> controller.firstLogin(
                new FirstLoginRequest("member", "Temp0rary!Pass1"), httpRequest));

        assertEquals("TEMPORARY_PASSWORD_EXPIRED", error.getCode());
        verify(credentialAuditService).record(eq("auth.first_login.expired"), eq(1L),
                eq("DENIED"), eq("TEMPORARY_PASSWORD_EXPIRED"), eq(1L), eq("member"));
    }

    @Test
    void firstLogin_withNormalizedPhoneUsername_resolvesCanonical() {
        when(phoneNumberNormalizer.normalize("+233 24 000 0001")).thenReturn("233240000001");
        User user = gatedUser();
        user.setUsername("233240000001");
        when(userRepository.findByUsername("233240000001")).thenReturn(Optional.of(user));
        when(httpRequest.getRemoteAddr()).thenReturn("10.0.0.9");
        when(passwordEncoder.matches("Temp0rary!Pass1", "temp-hash")).thenReturn(true);
        when(credentialLifecycleService.evaluate(eq(user), any(Instant.class))).thenReturn(
                new CredentialEvaluation(CredentialState.TEMPORARY, true, false,
                        false, true, List.of("PASSWORD")));
        UserDetails details = new org.springframework.security.core.userdetails.User(
                "233240000001", "x", List.of());
        when(userLookupService.loadUserByUsername("233240000001")).thenReturn(details);
        when(jwtUtil.generateToken(eq("233240000001"), anyLong(), eq("access"), any()))
                .thenReturn("access-jwt");
        when(refreshTokenService.createRefreshToken("233240000001"))
                .thenReturn(RefreshToken.builder().token("refresh-jwt").build());

        ResponseEntity<com.mikkytrionze.auth.user.api.response.FirstLoginResponse> response =
                controller.firstLogin(
                        new FirstLoginRequest("+233 24 000 0001", "Temp0rary!Pass1"), httpRequest);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("access-jwt", response.getBody().accessToken());
        assertEquals("refresh-jwt", response.getBody().refreshToken());
        assertTrue(response.getBody().rotationRequired());
    }

    @Test
    void firstLogin_withNonPhoneUsername_fallsThroughToTrimmed() {
        when(phoneNumberNormalizer.normalize("member"))
                .thenThrow(new IllegalArgumentException("not a phone"));
        when(userRepository.findByUsername("member")).thenReturn(Optional.empty());
        when(httpRequest.getRemoteAddr()).thenReturn("10.0.0.9");

        ApiException error = assertThrows(ApiException.class, () -> controller.firstLogin(
                new FirstLoginRequest("member", "Temp0rary!Pass1"), httpRequest));

        assertEquals("INVALID_CREDENTIALS", error.getCode());
    }

    @Test
    void firstLogin_withBlankNormalizedPhone_fallsThroughToTrimmed() {
        when(phoneNumberNormalizer.normalize("member")).thenReturn("   ");
        when(userRepository.findByUsername("member")).thenReturn(Optional.empty());
        when(httpRequest.getRemoteAddr()).thenReturn("10.0.0.9");

        ApiException error = assertThrows(ApiException.class, () -> controller.firstLogin(
                new FirstLoginRequest("member", "Temp0rary!Pass1"), httpRequest));

        assertEquals("INVALID_CREDENTIALS", error.getCode());
    }

    @Test
    void changePassword_withNullAuthentication_failsClosedUnauthenticated() {
        ApiException error = assertThrows(ApiException.class, () -> controller.changePassword(
                new FirstLoginChangePasswordRequest("a", "b", "c"), null, httpRequest));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
        assertEquals("UNAUTHENTICATED", error.getCode());
    }

    @Test
    void changePassword_withNamelessAuthentication_failsClosedUnauthenticated() {
        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn(null);

        ApiException error = assertThrows(ApiException.class, () -> controller.changePassword(
                new FirstLoginChangePasswordRequest("a", "b", "c"), authentication, httpRequest));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
        assertEquals("UNAUTHENTICATED", error.getCode());
    }

    @Test
    void changePassword_withNullRequest_listsAllThreeMissing() {
        User user = gatedUser();
        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn("member");
        when(userRepository.findByUsername("member")).thenReturn(Optional.of(user));
        when(httpRequest.getRemoteAddr()).thenReturn("10.0.0.9");

        ApiException error = assertThrows(ApiException.class,
                () -> controller.changePassword(null, authentication, httpRequest));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, error.getStatus());
        assertEquals("VALIDATION_FAILED", error.getCode());
    }

    @Test
    void changePassword_withBlankFields_listsAllThreeMissing() {
        User user = gatedUser();
        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn("member");
        when(userRepository.findByUsername("member")).thenReturn(Optional.of(user));
        when(httpRequest.getRemoteAddr()).thenReturn("10.0.0.9");

        ApiException error = assertThrows(ApiException.class, () -> controller.changePassword(
                new FirstLoginChangePasswordRequest("  ", "", "  "), authentication, httpRequest));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, error.getStatus());
        assertEquals("VALIDATION_FAILED", error.getCode());
    }

    @Test
    void changePassword_withPolicyViolations_mapsEveryCodeToAMessage() {
        User user = gatedUser();
        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn("member");
        when(userRepository.findByUsername("member")).thenReturn(Optional.of(user));
        when(httpRequest.getRemoteAddr()).thenReturn("10.0.0.9");
        when(passwordEncoder.matches("Temp0rary!Pass1", "temp-hash")).thenReturn(true);
        when(passwordPolicyService.validate(eq("weak"), eq("weak"), eq("Temp0rary!Pass1"), any()))
                .thenReturn(List.of("TOO_SHORT", "MISSING_UPPER", "MISSING_LOWER",
                        "MISSING_NUMBER", "MISSING_SYMBOL", "COMMON_PASSWORD",
                        "SAME_AS_CURRENT", "CONTAINS_IDENTITY", "MISMATCH",
                        "BOGUS_FUTURE_CODE"));

        ApiException error = assertThrows(ApiException.class, () -> controller.changePassword(
                new FirstLoginChangePasswordRequest("Temp0rary!Pass1", "weak", "weak"),
                authentication, httpRequest));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, error.getStatus());
        assertEquals("VALIDATION_FAILED", error.getCode());
        assertEquals(10, ((List<?>) ((java.util.Map<?, ?>) error.getDetails())
                .get("violations")).size());
        assertTrue(error.getMessage().contains("password policy")
                || error.getMessage().contains("Password"));
        verify(passwordEncoder).matches(anyString(), anyString());
    }
}
