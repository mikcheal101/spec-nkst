package com.mikkytrionze.auth.controller;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.application.service.RateLimitService;
import com.mikkytrionze.auth.common.infrastructure.config.RateLimitConfig;
import com.mikkytrionze.auth.user.api.FirstLoginController;
import com.mikkytrionze.auth.user.api.request.FirstLoginChangePasswordRequest;
import com.mikkytrionze.auth.user.api.response.SecurityState;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialEvaluation;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialState;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * US2/T049. Rotation is allowed without step-up, denial codes match the shared B1 matrix,
 * and every rejection performs zero writes.
 */
@ExtendWith(MockitoExtension.class)
class FirstLoginControllerTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private CredentialLifecycleService credentialLifecycleService;
    @Mock
    private PasswordPolicyService passwordPolicyService;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private RateLimitService rateLimitService;
    @Mock
    private RateLimitConfig rateLimitConfig;

    private FirstLoginController controller;
    private final UsernamePasswordAuthenticationToken authentication =
            new UsernamePasswordAuthenticationToken("temp-user", null, List.of());
    private final MockHttpServletRequest httpRequest = new MockHttpServletRequest();

    @BeforeEach
    void setUp() {
        controller = new FirstLoginController(userRepository, credentialLifecycleService,
                passwordPolicyService, passwordEncoder, rateLimitService, rateLimitConfig);
        httpRequest.setRemoteAddr("10.0.0.1");
        lenient().when(rateLimitConfig.getFirstLoginMaxAttempts()).thenReturn(5);
        lenient().when(rateLimitConfig.getFirstLoginWindowMinutes()).thenReturn(15);
    }

    private User temporaryUser(AccountStatus status) {
        return User.builder().id(1L).username("temp-user").accountStatus(status)
                .password("hashed").mustChangePassword(true).credentialStateVersion(3L).build();
    }

    private FirstLoginChangePasswordRequest request() {
        return new FirstLoginChangePasswordRequest("Temp!Passw0rd1", "N3w!SecurePassphrase",
                "N3w!SecurePassphrase");
    }

    @SuppressWarnings("unchecked")
    private List<String> violationCodes(ApiException ex) {
        List<Map<String, Object>> violations =
                (List<Map<String, Object>>) ex.getDetails().get("violations");
        return violations.stream().map(v -> (String) v.get("code")).toList();
    }

    @Test
    void rotatesCredentialWithoutStepUp() {
        User user = temporaryUser(AccountStatus.ACTIVE);
        when(userRepository.findByUsername("temp-user")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Temp!Passw0rd1", "hashed")).thenReturn(true);
        when(passwordPolicyService.validate(eq("N3w!SecurePassphrase"), eq("N3w!SecurePassphrase"),
                eq("Temp!Passw0rd1"), any(PasswordPolicyService.PasswordIdentity.class)))
                .thenReturn(List.of());
        when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenReturn(new CredentialEvaluation(CredentialState.ACTIVE, false, false, false,
                        false, List.of()));

        ResponseEntity<SecurityState> response = controller.changePassword(request(), authentication,
                httpRequest);

        assertEquals(200, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertFalse(response.getBody().mustChangePassword());
        assertFalse(response.getBody().onboardingRequired());
        assertEquals("ACTIVE", response.getBody().credentialState());
        verify(credentialLifecycleService).rotate(user, "N3w!SecurePassphrase", 1L, "temp-user");
        verify(credentialLifecycleService).assertCanAuthenticate(eq(user), any(Instant.class));
    }

    @Test
    void rejectsWeakShortIdentityAndMismatchViolationsWithStableCodesAndNoWrites() {
        User user = temporaryUser(AccountStatus.ACTIVE);
        when(userRepository.findByUsername("temp-user")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(true);
        when(passwordPolicyService.validate(anyString(), anyString(), anyString(), any()))
                .thenReturn(List.of("TOO_SHORT", "CONTAINS_IDENTITY", "MISMATCH"));

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.changePassword(request(), authentication, httpRequest));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("PASSWORD_POLICY_VIOLATION", ex.getCode());
        assertEquals(List.of("TOO_SHORT", "CONTAINS_IDENTITY", "MISMATCH"), violationCodes(ex));
        verify(credentialLifecycleService, never()).rotate(any(), anyString(), anyLong(), anyString());
        verify(userRepository, never()).save(any());
    }

    @Test
    void rejectsExpiredTemporaryCredentialWith401AndNoWrites() {
        User user = temporaryUser(AccountStatus.ACTIVE);
        when(userRepository.findByUsername("temp-user")).thenReturn(Optional.of(user));
        doThrow(new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_TEMPORARY_CREDENTIAL_EXPIRED",
                "The temporary credential has expired"))
                .when(credentialLifecycleService).assertCanAuthenticate(eq(user), any(Instant.class));

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.changePassword(request(), authentication, httpRequest));

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        assertEquals("AUTH_TEMPORARY_CREDENTIAL_EXPIRED", ex.getCode());
        verify(passwordEncoder, never()).matches(anyString(), anyString());
        verify(credentialLifecycleService, never()).rotate(any(), anyString(), anyLong(), anyString());
        verify(userRepository, never()).save(any());
    }

    @Test
    void rejectsDisabledAccountWith401NotEligibleAndNoWrites() {
        User user = temporaryUser(AccountStatus.DISABLED);
        when(userRepository.findByUsername("temp-user")).thenReturn(Optional.of(user));
        doThrow(new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_ACCOUNT_NOT_ELIGIBLE",
                "Account is not eligible to authenticate"))
                .when(credentialLifecycleService).assertCanAuthenticate(eq(user), any(Instant.class));

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.changePassword(request(), authentication, httpRequest));

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        assertEquals("AUTH_ACCOUNT_NOT_ELIGIBLE", ex.getCode());
        verify(credentialLifecycleService, never()).rotate(any(), anyString(), anyLong(), anyString());
        verify(userRepository, never()).save(any());
    }

    @Test
    void rejectsRateLimitedAttemptWithoutChangingState() {
        User user = temporaryUser(AccountStatus.ACTIVE);
        when(userRepository.findByUsername("temp-user")).thenReturn(Optional.of(user));
        doThrow(new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many requests",
                Map.of("retryAfterSeconds", 900)))
                .when(rateLimitService).check(anyString(), anyInt(), anyInt());

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.changePassword(request(), authentication, httpRequest));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, ex.getStatus());
        assertEquals("RATE_LIMITED", ex.getCode());
        assertEquals(900, ex.getDetails().get("retryAfterSeconds"));
        verify(credentialLifecycleService, never()).rotate(any(), anyString(), anyLong(), anyString());
        verify(userRepository, never()).save(any());
    }

    @Test
    void rejectsUnauthenticatedCallBeforeAnyLookup() {
        ApiException ex = assertThrows(ApiException.class,
                () -> controller.changePassword(request(), null, httpRequest));

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        assertEquals("AUTH_UNAUTHORIZED", ex.getCode());
        verifyNoInteractions(userRepository);
    }

    @Test
    void rejectsAnAuthenticationWithoutAName() {
        Authentication nameless = mock(Authentication.class);
        when(nameless.getName()).thenReturn(null);

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.changePassword(request(), nameless, httpRequest));

        assertEquals("AUTH_UNAUTHORIZED", ex.getCode());
        verifyNoInteractions(userRepository);
    }

    @Test
    void rejectsAnAccountThatNoLongerExists() {
        when(userRepository.findByUsername("temp-user")).thenReturn(Optional.empty());

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.changePassword(request(), authentication, httpRequest));

        assertEquals("AUTH_ACCOUNT_NOT_ELIGIBLE", ex.getCode());
        verify(credentialLifecycleService, never()).assertCanAuthenticate(any(), any());
    }

    @Test
    void aNullHttpRequestFallsBackToTheUnknownRateLimitSource() {
        User user = temporaryUser(AccountStatus.ACTIVE);
        when(userRepository.findByUsername("temp-user")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Temp!Passw0rd1", "hashed")).thenReturn(true);
        when(passwordPolicyService.validate(anyString(), anyString(), anyString(), any()))
                .thenReturn(List.of());
        when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenReturn(new CredentialEvaluation(CredentialState.ACTIVE, false, false, false,
                        false, List.of()));

        ResponseEntity<SecurityState> response = controller.changePassword(request(), authentication,
                null);

        assertEquals(200, response.getStatusCode().value());
        verify(rateLimitService).check("first-login:unknown:temp-user", 5, 15);
    }

    @Test
    void rejectsAnAccountThatIsNoLongerGatedForRotation() {
        User user = User.builder().id(1L).username("temp-user").accountStatus(AccountStatus.ACTIVE)
                .password("hashed").mustChangePassword(false).credentialStateVersion(3L).build();
        when(userRepository.findByUsername("temp-user")).thenReturn(Optional.of(user));

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.changePassword(request(), authentication, httpRequest));

        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        assertEquals("AUTH_SECURITY_STATE_REQUIRED", ex.getCode());
        verify(passwordEncoder, never()).matches(anyString(), anyString());
    }

    @Test
    void rejectsAWrongCurrentCredentialWithoutWriting() {
        User user = temporaryUser(AccountStatus.ACTIVE);
        when(userRepository.findByUsername("temp-user")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(false);

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.changePassword(request(), authentication, httpRequest));

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        assertEquals("AUTH_INVALID_CREDENTIALS", ex.getCode());
        verify(credentialLifecycleService, never()).rotate(any(), anyString(), anyLong(), anyString());
        verify(userRepository, never()).save(any());
    }

    @Test
    void mapsEveryPolicyCodeToAFieldMessage() {
        User user = temporaryUser(AccountStatus.ACTIVE);
        when(userRepository.findByUsername("temp-user")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(true);
        when(passwordPolicyService.validate(anyString(), anyString(), anyString(), any()))
                .thenReturn(List.of("MISSING_UPPER", "MISSING_LOWER", "MISSING_NUMBER",
                        "MISSING_SYMBOL", "COMMON_PASSWORD", "SAME_AS_CURRENT", "UNKNOWN_CODE"));

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.changePassword(request(), authentication, httpRequest));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> violations =
                (List<Map<String, Object>>) ex.getDetails().get("violations");
        assertEquals(List.of("Add an upper-case letter", "Add a lower-case letter",
                "Add a number", "Add a symbol", "Choose a less common password",
                "The new password must differ from the current one",
                "The password does not satisfy the policy"),
                violations.stream().map(v -> v.get("message")).toList());
        verify(credentialLifecycleService, never()).rotate(any(), anyString(), anyLong(), anyString());
    }
}
