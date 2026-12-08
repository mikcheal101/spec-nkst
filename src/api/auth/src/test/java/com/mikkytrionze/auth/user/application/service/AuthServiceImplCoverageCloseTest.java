package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.application.service.AuditLogService;
import com.mikkytrionze.auth.user.api.request.SignInRequest;
import com.mikkytrionze.auth.user.domain.repository.RefreshTokenRepository;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.auth.user.domain.service.RefreshTokenService;
import com.mikkytrionze.auth.user.domain.service.TokenBlacklistService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Coverage-close tests for {@link AuthServiceImpl}: the no-request-context source
 * fallback, the null-password validation branch and the unknown-code default message.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceImplCoverageCloseTest {

    @Mock AuthenticationManager authenticationManager;
    @Mock JwtUtil jwtUtil;
    @Mock UserRepository userRepository;
    @Mock RefreshTokenRepository refreshTokenRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock TokenBlacklistService tokenBlacklistService;
    @Mock RefreshTokenService refreshTokenService;
    @Mock RateLimitService rateLimitService;
    @Mock AuditLogService auditLogService;
    @Mock CredentialLifecycleService credentialLifecycleService;
    @Mock PhoneNumberNormalizer phoneNumberNormalizer;

    private AuthServiceImpl authService;

    @BeforeEach
    void setUp() {
        authService = new AuthServiceImpl(authenticationManager, jwtUtil, userRepository,
                refreshTokenRepository, passwordEncoder, tokenBlacklistService,
                refreshTokenService, rateLimitService, auditLogService,
                credentialLifecycleService, phoneNumberNormalizer);
    }

    @Test
    void authenticateUser_withoutRequestContext_recordsUnknownSource() {
        ApiException error = assertThrows(ApiException.class,
                () -> authService.authenticateUser(null));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, error.getStatus());
        assertEquals("VALIDATION_FAILED", error.getCode());
    }

    @Test
    void authenticateUser_withNullPassword_recordsPasswordRequired() {
        when(phoneNumberNormalizer.normalize(anyString())).thenReturn("");
        when(userRepository.findByUsername("member")).thenReturn(Optional.empty());
        SignInRequest request = SignInRequest.builder().username("member").build();

        ApiException error = assertThrows(ApiException.class,
                () -> authService.authenticateUser(request));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, error.getStatus());
        assertEquals("VALIDATION_FAILED", error.getCode());
    }

    @Test
    @SuppressWarnings("unchecked")
    void validationDetails_mapsKnownCodesAndDefaultsUnknownOnes() {
        Map<String, Object> known = AuthServiceImpl.validationDetails(
                List.of("USERNAME_REQUIRED", "PASSWORD_REQUIRED"));
        List<Map<String, String>> knownViolations =
                (List<Map<String, String>>) known.get("violations");

        assertEquals("Username is required", knownViolations.get(0).get("message"));
        assertEquals("Password is required", knownViolations.get(1).get("message"));

        Map<String, Object> unknown = AuthServiceImpl.validationDetails(
                List.of("FUTURE_CODE"));
        List<Map<String, String>> unknownViolations =
                (List<Map<String, String>>) unknown.get("violations");

        assertEquals("FUTURE_CODE", unknownViolations.get(0).get("code"));
        assertEquals("The request is not valid", unknownViolations.get(0).get("message"));
    }
}
