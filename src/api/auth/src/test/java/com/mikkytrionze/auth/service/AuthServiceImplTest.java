package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.user.api.request.SignInRequest;
import com.mikkytrionze.auth.user.api.request.SignOutRequest;
import com.mikkytrionze.auth.user.api.response.SignInResponse;
import com.mikkytrionze.auth.user.domain.model.RefreshToken;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.RefreshTokenRepository;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import com.mikkytrionze.auth.user.domain.service.RefreshTokenService;
import com.mikkytrionze.auth.user.domain.service.TokenBlacklistService;
import com.mikkytrionze.auth.user.application.service.AuthServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private JwtUtil jwtUtil;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private TokenBlacklistService tokenBlacklistService;

    @Mock
    private com.mikkytrionze.auth.user.application.service.RateLimitService rateLimitService;
    @Mock
    private com.mikkytrionze.auth.common.application.service.AuditLogService auditLogService;
    @Mock
    private com.mikkytrionze.auth.user.application.service.CredentialLifecycleService credentialLifecycleService;
    @Mock
    private com.mikkytrionze.auth.user.application.service.PhoneNumberNormalizer phoneNumberNormalizer;

    private AuthServiceImpl authService;

    @BeforeEach
    void setUp() {
        authService = new AuthServiceImpl(authenticationManager,
                jwtUtil,
                userRepository,
                refreshTokenRepository,
                passwordEncoder,
                tokenBlacklistService,
                refreshTokenService,
                rateLimitService,
                auditLogService,
                credentialLifecycleService,
                phoneNumberNormalizer);
        org.springframework.test.util.ReflectionTestUtils.setField(authService, "accessTtlMinutes", 15L);
        lenient().when(phoneNumberNormalizer.normalize(anyString())).thenReturn("");
        lenient().when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenReturn(new com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialEvaluation(
                        com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialState.ACTIVE,
                        false, false, false, false, java.util.List.of()));
    }

    @Test
    void authenticateUser_withValidCredentials_returnsToken() {
        String username = "test-user";
        String password = "test-password";
        String expectedToken = "jwt-token";
        RefreshToken refreshToken = RefreshToken.builder()
                .user(User.builder().build())
                .id(99L)
                .expiryDate(Instant.now())
                .token("refresh-token")
                .build();

        SignInRequest request = SignInRequest.builder()
                .username(username)
                .password(password)
                .build();

        UserDetails userDetails = new org.springframework.security.core.userdetails.User(
                username, password, Collections.emptyList());

        Authentication authentication = mock(Authentication.class);
        when(authentication.getPrincipal()).thenReturn(userDetails);
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenReturn(authentication);
        when(userRepository.findByUsername(username)).thenReturn(Optional.of(User.builder().id(1L).username(username).accountStatus(AccountStatus.ACTIVE).permissionEpoch(0L).build()));
        when(jwtUtil.generateToken(eq(username), anyLong(), eq("access"), any(Map.class))).thenReturn(expectedToken);
        when(refreshTokenService.createRefreshToken(username)).thenReturn(refreshToken);

        SignInResponse response = authService.authenticateUser(request);

        assertEquals(expectedToken, response.getToken());
        assertEquals(expectedToken, response.getAccessToken());
        assertEquals(refreshToken.getToken(), response.getRefreshToken());
        verify(authenticationManager).authenticate(any(UsernamePasswordAuthenticationToken.class));
        verify(jwtUtil).generateToken(eq(username), anyLong(), eq("access"), any(Map.class));
    }

    @Test
    void authenticateUser_withInvalidCredentials_throwsException() {
        SignInRequest request = SignInRequest.builder()
                .username("test-user")
                .password("wrong-password")
                .build();

        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenThrow(new BadCredentialsException("Bad credentials"));

        assertThrows(com.mikkytrionze.auth.common.application.exception.ApiException.class, () -> authService.authenticateUser(request));
    }

    @Test
    void logOutUser_withValidRefreshToken_deletesAndReturnsTrue() {
        String refreshTokenValue = "valid-refresh-jwt";
        SignOutRequest request = SignOutRequest.builder()
                .refreshToken(refreshTokenValue)
                .build();
        RefreshToken storedToken = RefreshToken.builder().token(refreshTokenValue).user(User.builder().id(1L).username("u").build()).build();

        when(refreshTokenRepository.findByToken(refreshTokenValue)).thenReturn(Optional.of(storedToken));

        Boolean result = authService.logOutUser(request);

        assertTrue(result);
        verify(refreshTokenRepository).findByToken(refreshTokenValue);
        verify(refreshTokenRepository).save(storedToken);
        verify(tokenBlacklistService, never()).blacklist(any(), anyLong());
    }

    @Test
    void logOutUser_withNonExistentToken_throws() {
        String token = "nonexistent-token";
        SignOutRequest request = SignOutRequest.builder().refreshToken(token).build();

        when(refreshTokenRepository.findByToken(token)).thenReturn(Optional.empty());

        // T159 (019; FR-015): sign-out unknown-token stays the pre-019 surface
        // 400 AUTH_INVALID_REFRESH_TOKEN (not refresh 401 INVALID_CREDENTIALS).
        com.mikkytrionze.auth.common.application.exception.ApiException ex = assertThrows(com.mikkytrionze.auth.common.application.exception.ApiException.class, () -> authService.logOutUser(request));
        assertEquals(400, ex.getStatus().value());
        assertEquals("AUTH_INVALID_REFRESH_TOKEN", ex.getCode());
        verify(refreshTokenRepository).findByToken(token);
        verify(refreshTokenRepository, never()).save(any());
        verify(tokenBlacklistService, never()).blacklist(any(), anyLong());
    }

    @Test
    void logOutUser_withAccessToken_blacklistsJtiAndDeletesRefresh() {
        String refreshTokenValue = "valid-refresh-jwt";
        String accessToken = "access-jwt-token";
        String jti = "uuid-jti";
        SignOutRequest request = SignOutRequest.builder()
                .accessToken(accessToken)
                .refreshToken(refreshTokenValue)
                .build();
        RefreshToken storedToken = RefreshToken.builder().token(refreshTokenValue).user(User.builder().id(1L).username("u").build()).build();

        when(jwtUtil.getTokenIdFromToken(accessToken)).thenReturn(jti);
        when(jwtUtil.getExpirationFromToken(accessToken)).thenReturn(System.currentTimeMillis() + 1800000L);
        when(refreshTokenRepository.findByToken(refreshTokenValue)).thenReturn(Optional.of(storedToken));

        Boolean result = authService.logOutUser(request);

        assertTrue(result);
        verify(jwtUtil).getTokenIdFromToken(accessToken);
        verify(jwtUtil).getExpirationFromToken(accessToken);
        verify(tokenBlacklistService).blacklist(eq(jti), anyLong());
        verify(refreshTokenRepository).findByToken(refreshTokenValue);
        verify(refreshTokenRepository).save(storedToken);
    }

    @Test
    void logOutUser_withExpiredAccessToken_skipsBlacklistButDeletesRefresh() {
        String refreshTokenValue = "valid-refresh-jwt";
        String accessToken = "expired-access-jwt";
        SignOutRequest request = SignOutRequest.builder()
                .accessToken(accessToken)
                .refreshToken(refreshTokenValue)
                .build();
        RefreshToken storedToken = RefreshToken.builder().token("valid-refresh-jwt").user(User.builder().id(1L).username("u").build()).build();

        when(jwtUtil.getTokenIdFromToken(accessToken)).thenReturn("some-jti");
        when(jwtUtil.getExpirationFromToken(accessToken)).thenReturn(-1000L);
        when(refreshTokenRepository.findByToken(refreshTokenValue)).thenReturn(Optional.of(storedToken));

        Boolean result = authService.logOutUser(request);

        assertTrue(result);
        verify(jwtUtil).getTokenIdFromToken(accessToken);
        verify(jwtUtil).getExpirationFromToken(accessToken);
        verify(tokenBlacklistService, never()).blacklist(any(), anyLong());
        verify(refreshTokenRepository).save(storedToken);
    }

    @Test
    void authenticateUser_withDisabledAccount_throwsNotEligibleAndAuditsDenial() {
        SignInRequest request = SignInRequest.builder().username("disabled-user").password("pw").build();
        when(userRepository.findByUsername("disabled-user")).thenReturn(Optional.of(User.builder().id(9L).username("disabled-user").accountStatus(AccountStatus.DISABLED).permissionEpoch(0L).build()));

        // T083 (FR-015): disabled accounts share the exact non-disclosing
        // 401 INVALID_CREDENTIALS shape as unknown accounts; the audit row
        // carries no username-existence signal.
        com.mikkytrionze.auth.common.application.exception.ApiException ex = assertThrows(com.mikkytrionze.auth.common.application.exception.ApiException.class, () -> authService.authenticateUser(request));
        assertEquals(401, ex.getStatus().value());
        assertEquals("INVALID_CREDENTIALS", ex.getCode());
        assertEquals("Invalid credentials", ex.getMessage());
        verify(auditLogService).record(eq("AUTH_SIGN_IN"), eq("USER"), isNull(), eq("DENIED"), eq("INVALID_CREDENTIALS"), isNull(), isNull(), any(), any(), any(), any());
        verify(jwtUtil, never()).generateToken(any(), anyLong(), any(), any());
    }

    @Test
    void authenticateUser_withBadCredentials_throwsStandardized401AndAudits() {
        SignInRequest request = SignInRequest.builder().username("bad-user").password("wrong").build();
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class))).thenThrow(new BadCredentialsException("bad"));

        com.mikkytrionze.auth.common.application.exception.ApiException ex = assertThrows(com.mikkytrionze.auth.common.application.exception.ApiException.class, () -> authService.authenticateUser(request));
        assertEquals(401, ex.getStatus().value());
        assertEquals("INVALID_CREDENTIALS", ex.getCode());
        assertEquals("Invalid credentials", ex.getMessage());
        // T125 (019; FR-015): the denial audit row carries no username-existence
        // signal — the presented username is nulled (IP/source kept).
        verify(auditLogService).record(eq("AUTH_SIGN_IN"), eq("USER"), isNull(), eq("DENIED"), eq("INVALID_CREDENTIALS"), isNull(), isNull(), any(), any(), any(), any());
    }

    @Test
    void authenticateUser_withBlankFields_auditsValidationWithNoUsernameSignal() {
        // T125 (019; FR-015; auth-contract §5.6): validation-failure rows keep
        // IP/source but null the presented username (no existence signal).
        com.mikkytrionze.auth.common.application.exception.ApiException ex = assertThrows(
                com.mikkytrionze.auth.common.application.exception.ApiException.class,
                () -> authService.authenticateUser(SignInRequest.builder()
                        .username("ghost-presented").password("   ").build()));

        assertEquals(422, ex.getStatus().value());
        assertEquals("VALIDATION_FAILED", ex.getCode());
        verify(auditLogService).record(eq("AUTH_SIGN_IN"), eq("USER"), isNull(), eq("DENIED"),
                eq("VALIDATION_FAILED"), isNull(), isNull(), any(), any(), any(), any());
        verify(authenticationManager, never()).authenticate(any());
    }

    @Test
    void authenticateUser_successIncludesPermissionEpochClaim() {
        String username = "epoch-user";
        SignInRequest request = SignInRequest.builder().username(username).password("pw").build();
        UserDetails userDetails = new org.springframework.security.core.userdetails.User(username, "pw", Collections.emptyList());
        Authentication authentication = mock(Authentication.class);
        when(authentication.getPrincipal()).thenReturn(userDetails);
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class))).thenReturn(authentication);
        when(userRepository.findByUsername(username)).thenReturn(Optional.of(User.builder().id(7L).username(username).accountStatus(AccountStatus.ACTIVE).permissionEpoch(3L).build()));
        when(refreshTokenService.createRefreshToken(username)).thenReturn(RefreshToken.builder().token("rt").build());
        when(jwtUtil.generateToken(eq(username), anyLong(), eq("access"), any(Map.class))).thenReturn("at");

        SignInResponse response = authService.authenticateUser(request);

        assertEquals(3L, response.getPermissionsVersion());
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<Map<String, Object>> claims = org.mockito.ArgumentCaptor.forClass(Map.class);
        verify(jwtUtil).generateToken(eq(username), anyLong(), eq("access"), claims.capture());
        assertEquals(3L, claims.getValue().get("perm_epoch"));
        assertEquals(7L, claims.getValue().get("uid"));
    }

    @Test
    void logOutUser_withBlankAccessToken_skipsBlacklistAndDeletesRefresh() {
        String refreshTokenValue = "valid-refresh-jwt";
        SignOutRequest request = SignOutRequest.builder()
                .accessToken("   ")
                .refreshToken(refreshTokenValue)
                .build();
        RefreshToken storedToken = RefreshToken.builder().token("valid-refresh-jwt").user(User.builder().id(1L).username("u").build()).build();

        when(refreshTokenRepository.findByToken(refreshTokenValue)).thenReturn(Optional.of(storedToken));

        Boolean result = authService.logOutUser(request);

        assertTrue(result);
        verify(tokenBlacklistService, never()).blacklist(any(), anyLong());
        verify(refreshTokenRepository).save(storedToken);
    }

    @Test
    void logOutUser_withBlacklistException_throws503AndLeavesRefreshUntouched() {
        // T180 (019; Odin M3) — logout is all-or-nothing: a blacklist-write
        // failure throws 503 (with Retry-After so the client retries the whole
        // logout) BEFORE the refresh token is touched, instead of revoking the
        // refresh while the access token stays usable.
        String refreshTokenValue = "valid-refresh-jwt";
        String accessToken = "access-jwt-token";
        SignOutRequest request = SignOutRequest.builder()
                .accessToken(accessToken)
                .refreshToken(refreshTokenValue)
                .build();
        RefreshToken storedToken = RefreshToken.builder().token("valid-refresh-jwt").user(User.builder().id(1L).username("u").build()).build();

        when(jwtUtil.getTokenIdFromToken(accessToken)).thenThrow(new RuntimeException("Redis down"));

        com.mikkytrionze.auth.common.application.exception.ApiException ex = assertThrows(com.mikkytrionze.auth.common.application.exception.ApiException.class, () -> authService.logOutUser(request));

        assertEquals(503, ex.getStatus().value());
        assertEquals("SERVICE_UNAVAILABLE", ex.getCode());
        assertEquals(30, ex.getDetails().get("retryAfterSeconds"));
        verify(refreshTokenRepository, never()).findByToken(anyString());
        verify(refreshTokenRepository, never()).save(any());
    }

    // ---------------------------------------------------------------
    // US2/T047: sign-in security state, canonicalization and gating
    // ---------------------------------------------------------------

    private record SignInResult(SignInResponse response, Map<String, Object> claims) {
    }

    private SignInResult signIn(String rawUsername, String canonicalUsername, User user) {
        SignInRequest request = SignInRequest.builder().username(rawUsername).password("pw").build();
        UserDetails userDetails = new org.springframework.security.core.userdetails.User(
                canonicalUsername, "pw", Collections.emptyList());
        Authentication authentication = mock(Authentication.class);
        when(authentication.getPrincipal()).thenReturn(userDetails);
        if (!rawUsername.equals(canonicalUsername)) {
            lenient().when(phoneNumberNormalizer.normalize(rawUsername)).thenReturn(canonicalUsername);
        }
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenReturn(authentication);
        when(userRepository.findByUsername(canonicalUsername)).thenReturn(Optional.of(user));
        when(refreshTokenService.createRefreshToken(canonicalUsername))
                .thenReturn(RefreshToken.builder().token("rt").build());
        when(jwtUtil.generateToken(eq(canonicalUsername), anyLong(), eq("access"), any(Map.class)))
                .thenReturn("at");

        SignInResponse response = authService.authenticateUser(request);

        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<Map<String, Object>> claims =
                org.mockito.ArgumentCaptor.forClass(Map.class);
        verify(jwtUtil).generateToken(eq(canonicalUsername), anyLong(), eq("access"), claims.capture());
        return new SignInResult(response, claims.getValue());
    }

    @Test
    void authenticateUser_canonicalizesPhoneNumberForLookupAndToken() {
        String raw = "0801 234 5678";
        String canonical = "2348012345678";

        SignInResult result = signIn(raw, canonical,
                User.builder().id(5L).username(canonical).accountStatus(AccountStatus.ACTIVE)
                        .permissionEpoch(0L).build());

        org.mockito.ArgumentCaptor<UsernamePasswordAuthenticationToken> authCaptor =
                org.mockito.ArgumentCaptor.forClass(UsernamePasswordAuthenticationToken.class);
        verify(authenticationManager).authenticate(authCaptor.capture());
        assertEquals(canonical, authCaptor.getValue().getPrincipal());
        verify(userRepository, atLeastOnce()).findByUsername(canonical);
        assertEquals(5L, result.claims().get("uid"));
        assertEquals("at", result.response().getAccessToken());
    }

    @Test
    void authenticateUser_whenRotationRequired_receivesGatedStateWithoutBeingDenied() {
        User user = User.builder().id(7L).username("gate-user").accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L).mustChangePassword(true).credentialStateVersion(4L).build();
        when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenReturn(new com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialEvaluation(
                        com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialState.TEMPORARY,
                        true, false, false, true, java.util.List.of("PASSWORD")));

        SignInResult result = signIn("gate-user", "gate-user", user);
        SignInResponse response = result.response();
        Map<String, Object> claims = result.claims();

        assertNotNull(response.getSecurityState());
        assertTrue(response.getSecurityState().mustChangePassword());
        assertTrue(response.getSecurityState().onboardingRequired());
        assertEquals(java.util.List.of("PASSWORD"), response.getSecurityState().onboardingMissing());
        assertEquals("TEMPORARY", response.getSecurityState().credentialState());
        assertEquals(4L, response.getSecurityState().credentialEpoch());
        assertEquals(Boolean.TRUE, response.getMustChangePassword());
        assertEquals(Boolean.TRUE, claims.get("must_change_password"));
        assertEquals(Boolean.TRUE, claims.get("onboarding_required"));
        assertEquals(java.util.List.of("PASSWORD"), claims.get("onboarding_missing"));
        assertEquals("TEMPORARY", claims.get("cred_state"));
        assertEquals(4L, claims.get("cred_epoch"));
        assertEquals(1, claims.get("sec_state_v"));
        verify(credentialLifecycleService).assertCanAuthenticate(eq(user), any(Instant.class));
    }

    @Test
    void authenticateUser_whenRotationPending_returnsGatedSuccessNever403() {
        // T107 (019; auth-contract §5.4): A3 never denies rotation-pending
        // accounts with 403 ROTATION_REQUIRED. It returns a gated 200 session
        // (rotationRequired: true); enforcement stays with the filters, which
        // deny every protected route with the authoritative 403.
        User user = User.builder().id(13L).username("pending-user").accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L).mustChangePassword(true).credentialStateVersion(4L).build();
        when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenReturn(new com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialEvaluation(
                        com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialState.TEMPORARY,
                        true, false, false, true, java.util.List.of("PASSWORD")));

        SignInResult result = signIn("pending-user", "pending-user", user);

        // Reaching this line pins the decision: authenticateUser returned
        // instead of throwing, so no 403 ROTATION_REQUIRED escapes A3.
        assertEquals(Boolean.TRUE, result.response().getRotationRequired());
        assertTrue(result.response().getSecurityState().mustChangePassword());
        verify(auditLogService).record(eq("AUTH_SIGN_IN"), eq("USER"), eq("13"), eq("SUCCESS"),
                isNull(), eq(13L), eq("pending-user"), isNull(), isNull(), any(), any());
    }

    @Test
    void authenticateUser_whenProfileIncomplete_reportsOnboardingWithoutDenial() {
        User user = User.builder().id(8L).username("profile-user").accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L).profileRequired(true).credentialStateVersion(2L).build();
        when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenReturn(new com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialEvaluation(
                        com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialState.ACTIVE,
                        false, false, true, true, java.util.List.of("PROFILE")));

        Map<String, Object> claims = signIn("profile-user", "profile-user", user).claims();

        assertEquals(Boolean.FALSE, claims.get("must_change_password"));
        assertEquals(Boolean.TRUE, claims.get("onboarding_required"));
        assertEquals(java.util.List.of("PROFILE"), claims.get("onboarding_missing"));
        assertEquals("ACTIVE", claims.get("cred_state"));
    }

    @Test
    void authenticateUser_activeAccountMirrorsLegacyMustChangePasswordFalse() {
        User user = User.builder().id(9L).username("active-user").accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L).build();

        SignInResponse response = signIn("active-user", "active-user", user).response();

        assertEquals(Boolean.FALSE, response.getMustChangePassword());
        assertFalse(response.getSecurityState().mustChangePassword());
        assertEquals("ACTIVE", response.getSecurityState().credentialState());
    }

    @Test
    void authenticateUser_whenTemporaryCredentialExpired_deniesWithoutTokenOrDetails() {
        User user = User.builder().id(10L).username("expired-user").accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L).mustChangePassword(true).build();
        when(userRepository.findByUsername("expired-user")).thenReturn(Optional.of(user));
        UserDetails userDetails = new org.springframework.security.core.userdetails.User(
                "expired-user", "pw", Collections.emptyList());
        Authentication authentication = mock(Authentication.class);
        lenient().when(authentication.getPrincipal()).thenReturn(userDetails);
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenReturn(authentication);
        doThrow(new com.mikkytrionze.auth.common.application.exception.ApiException(
                org.springframework.http.HttpStatus.UNAUTHORIZED, "AUTH_TEMPORARY_CREDENTIAL_EXPIRED",
                "The temporary credential has expired"))
                .when(credentialLifecycleService).assertCanAuthenticate(any(User.class), any(Instant.class));

        // T108 (019; FR-015): lifecycle expiry never leaks to the wire — the
        // response shares the exact non-disclosing 401 INVALID_CREDENTIALS
        // shape, while the audit row keeps the internal
        // CREDENTIAL_EXPIRED_DENIED reason with no username signal (T125).
        com.mikkytrionze.auth.common.application.exception.ApiException ex = assertThrows(
                com.mikkytrionze.auth.common.application.exception.ApiException.class,
                () -> authService.authenticateUser(SignInRequest.builder()
                        .username("expired-user").password("pw").build()));

        assertEquals(401, ex.getStatus().value());
        assertEquals("INVALID_CREDENTIALS", ex.getCode());
        assertEquals("Invalid credentials", ex.getMessage());
        verify(auditLogService).record(eq("AUTH_SIGN_IN"), eq("USER"), isNull(), eq("DENIED"),
                eq("CREDENTIAL_EXPIRED_DENIED"), isNull(), isNull(), any(), any(), any(), any());
        verify(jwtUtil, never()).generateToken(any(), anyLong(), any(), any());
        verify(refreshTokenService, never()).createRefreshToken(anyString());
    }

    @Test
    void authenticateUser_suspendedAccountIsDeniedAsNotEligible() {
        SignInRequest request = SignInRequest.builder().username("suspended-user").password("pw").build();
        when(userRepository.findByUsername("suspended-user")).thenReturn(Optional.of(User.builder()
                .id(11L).username("suspended-user").accountStatus(AccountStatus.SUSPENDED)
                .permissionEpoch(0L).build()));

        // T083 (FR-015): same non-disclosing shape as disabled and unknown accounts.
        com.mikkytrionze.auth.common.application.exception.ApiException ex = assertThrows(
                com.mikkytrionze.auth.common.application.exception.ApiException.class,
                () -> authService.authenticateUser(request));

        assertEquals(401, ex.getStatus().value());
        assertEquals("INVALID_CREDENTIALS", ex.getCode());
        assertEquals("Invalid credentials", ex.getMessage());
        verify(auditLogService).record(eq("AUTH_SIGN_IN"), eq("USER"), isNull(),
                eq("DENIED"), eq("INVALID_CREDENTIALS"), isNull(), isNull(), any(), any(), any(), any());
        verify(authenticationManager, never()).authenticate(any());
        verify(jwtUtil, never()).generateToken(any(), anyLong(), any(), any());
    }

    @Test
    void authenticateUser_aNonExpiryLifecycleDenialIsMappedToNonDisclosing401() {
        User user = User.builder().id(12L).username("denied-user").accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L).build();
        when(userRepository.findByUsername("denied-user")).thenReturn(Optional.of(user));
        UserDetails userDetails = new org.springframework.security.core.userdetails.User(
                "denied-user", "pw", Collections.emptyList());
        Authentication authentication = mock(Authentication.class);
        lenient().when(authentication.getPrincipal()).thenReturn(userDetails);
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenReturn(authentication);
        doThrow(new com.mikkytrionze.auth.common.application.exception.ApiException(
                org.springframework.http.HttpStatus.UNAUTHORIZED, "AUTH_ACCOUNT_NOT_ELIGIBLE",
                "Account is not eligible"))
                .when(credentialLifecycleService).assertCanAuthenticate(any(User.class), any(Instant.class));

        // T108 (019; FR-015): lifecycle ineligibility never leaks to the wire
        // either — same 401 INVALID_CREDENTIALS shape; the audit row keeps the
        // internal ACCOUNT_NOT_ELIGIBLE reason with no username signal (T125).
        com.mikkytrionze.auth.common.application.exception.ApiException ex = assertThrows(
                com.mikkytrionze.auth.common.application.exception.ApiException.class,
                () -> authService.authenticateUser(SignInRequest.builder()
                        .username("denied-user").password("pw").build()));

        assertEquals(401, ex.getStatus().value());
        assertEquals("INVALID_CREDENTIALS", ex.getCode());
        assertEquals("Invalid credentials", ex.getMessage());
        verify(auditLogService).record(eq("AUTH_SIGN_IN"), eq("USER"), isNull(),
                eq("DENIED"), eq("ACCOUNT_NOT_ELIGIBLE"), isNull(), isNull(), any(), any(), any(), any());
        verify(auditLogService, never()).record(eq("AUTH_SIGN_IN"), eq("USER"), any(),
                eq("DENIED"), eq("CREDENTIAL_EXPIRED_DENIED"), any(), any(), any(), any(), any(), any());
        verify(jwtUtil, never()).generateToken(any(), anyLong(), any(), any());
    }

    @Test
    void authenticateUser_aNullUsernameResolvesToAnEmptyCanonicalValue() {
        com.mikkytrionze.auth.common.application.exception.ApiException ex = assertThrows(
                com.mikkytrionze.auth.common.application.exception.ApiException.class,
                () -> authService.authenticateUser(SignInRequest.builder()
                        .username(null).password("pw").build()));

        assertEquals(422, ex.getStatus().value());
        assertEquals("VALIDATION_FAILED", ex.getCode());
        verify(authenticationManager, never()).authenticate(any());
        verify(jwtUtil, never()).generateToken(any(), anyLong(), any(), any());
    }

    @Test
    void authenticateUser_whenRateLimited_recordsRateLimitedAuditAndThrows429() {
        // T095 (019; FR-012/FR-014): A3 mirrors A1/A2 — the fail-closed 429
        // keeps Retry-After details, changes no state, and records exactly one
        // rate_limited audit row at this layer (the limiter itself writes no
        // row). The row carries no username-existence signal.
        doThrow(new com.mikkytrionze.auth.common.application.exception.ApiException(
                org.springframework.http.HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                "Too many requests", java.util.Map.of("retryAfterSeconds", 900)))
                .when(rateLimitService).checkSignIn(anyString(), anyString());

        com.mikkytrionze.auth.common.application.exception.ApiException ex = assertThrows(
                com.mikkytrionze.auth.common.application.exception.ApiException.class,
                () -> authService.authenticateUser(SignInRequest.builder()
                        .username("limited-user").password("pw").build()));

        assertEquals(429, ex.getStatus().value());
        assertEquals("RATE_LIMITED", ex.getCode());
        assertEquals(900, ex.getDetails().get("retryAfterSeconds"));
        verify(auditLogService).record(eq("AUTH_SIGN_IN"), eq("USER"), isNull(), eq("DENIED"),
                eq("RATE_LIMITED"), isNull(), isNull(), any(), any(), any(), any());
        verify(authenticationManager, never()).authenticate(any());
        verify(jwtUtil, never()).generateToken(any(), anyLong(), any(), any());
        verify(refreshTokenService, never()).createRefreshToken(anyString());
    }
}
