package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.user.api.request.RefreshTokenRequest;
import com.mikkytrionze.auth.user.api.response.RefreshTokenResponse;
import com.mikkytrionze.auth.user.domain.model.RefreshToken;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.RefreshTokenRepository;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import com.mikkytrionze.auth.user.application.service.RefreshTokenServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationContextException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Optional;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private JwtUtil jwtUtil;
    @Mock
    private com.mikkytrionze.auth.user.application.service.RateLimitService rateLimitService;
    @Mock
    private com.mikkytrionze.auth.common.application.service.AuditLogService auditLogService;
    @Mock
    private com.mikkytrionze.auth.user.application.service.CredentialLifecycleService credentialLifecycleService;

    private RefreshTokenServiceImpl refreshTokenService;

    @BeforeEach
    void setUp() {
        refreshTokenService = new RefreshTokenServiceImpl(userRepository, refreshTokenRepository, jwtUtil, rateLimitService, auditLogService, credentialLifecycleService);
        ReflectionTestUtils.setField(refreshTokenService, "refreshExpirationMs", 86400000L);
        ReflectionTestUtils.setField(refreshTokenService, "accessTtlMinutes", 15L);
        lenient().when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenReturn(new com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialEvaluation(
                        com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialState.ACTIVE,
                        false, false, false, false, java.util.List.of()));
    }

    @Test
    void getRefreshToken_withValidNonExpiredToken_returnsNewJwt() {
        User user = User.builder().id(1L).username("test-user").accountStatus(AccountStatus.ACTIVE).permissionEpoch(0L).roles(Set.of()).build();
        RefreshToken storedToken = RefreshToken.builder().user(user).token("valid-refresh-jwt").expiryDate(Instant.now().plusMillis(100000)).build();
        storedToken.setFamilyId("fam1"); storedToken.setTokenJti("jti1");
        RefreshTokenRequest request = new RefreshTokenRequest("valid-refresh-jwt");

        when(refreshTokenRepository.findByTokenForUpdate("valid-refresh-jwt")).thenReturn(Optional.of(storedToken));
        when(userRepository.findByUsername("test-user")).thenReturn(Optional.of(user));
        when(jwtUtil.generateToken(eq("test-user"), anyLong(), eq("access"), any())).thenReturn("new-access-token");
        when(jwtUtil.generateToken(eq("test-user"), anyLong(), eq("refresh"), any())).thenReturn("new-refresh-token");

        RefreshTokenResponse result = refreshTokenService.getRefreshToken(request);

        assertEquals("new-access-token", result.getAccessToken());
        verify(refreshTokenRepository).findByTokenForUpdate("valid-refresh-jwt");
    }

    @Test
    void getRefreshToken_withExpiredToken_deletesAndThrows() {
        User user = User.builder().id(1L).username("test-user").build();
        RefreshToken expiredToken = RefreshToken.builder()
                .user(user)
                .token("expired-refresh-jwt")
                .expiryDate(Instant.now().minusMillis(1000))
                .build();
        RefreshTokenRequest request = new RefreshTokenRequest("expired-refresh-jwt");

        when(refreshTokenRepository.findByTokenForUpdate("expired-refresh-jwt")).thenReturn(Optional.of(expiredToken));

        com.mikkytrionze.auth.common.application.exception.ApiException exception = assertThrows(
                com.mikkytrionze.auth.common.application.exception.ApiException.class,
                () -> refreshTokenService.getRefreshToken(request)
        );
        // T094 (019; FR-015): expired tokens share the exact non-disclosing
        // 401 INVALID_CREDENTIALS shape as unknown tokens; the audit row
        // carries no token/user-existence signal.
        assertEquals(401, exception.getStatus().value());
        assertEquals("INVALID_CREDENTIALS", exception.getCode());
        assertEquals("Invalid credentials", exception.getMessage());
        verify(refreshTokenRepository).save(expiredToken);
        verify(auditLogService).record(eq("AUTH_REFRESH"), eq("USER"), isNull(), eq("DENIED"), eq("INVALID_CREDENTIALS"), isNull(), isNull(), any(), any(), any(), any());
        verify(jwtUtil, never()).generateToken(any());
    }

    @Test
    void getRefreshToken_withNonExistentToken_throws() {
        RefreshTokenRequest request = new RefreshTokenRequest("nonexistent-refresh-jwt");

        when(refreshTokenRepository.findByTokenForUpdate("nonexistent-refresh-jwt")).thenReturn(Optional.empty());

        com.mikkytrionze.auth.common.application.exception.ApiException exception = assertThrows(
                com.mikkytrionze.auth.common.application.exception.ApiException.class,
                () -> refreshTokenService.getRefreshToken(request)
        );
        // T094 (019; FR-015): unknown tokens share the exact non-disclosing
        // 401 INVALID_CREDENTIALS shape as every other refresh denial.
        assertEquals(401, exception.getStatus().value());
        assertEquals("INVALID_CREDENTIALS", exception.getCode());
        assertEquals("Invalid credentials", exception.getMessage());
        verify(refreshTokenRepository).findByTokenForUpdate("nonexistent-refresh-jwt");
        verify(refreshTokenRepository, never()).delete(any());
        verify(auditLogService).record(eq("AUTH_REFRESH"), eq("USER"), isNull(), eq("DENIED"), eq("INVALID_CREDENTIALS"), isNull(), isNull(), any(), any(), any(), any());
        verify(jwtUtil, never()).generateToken(any());
    }

    @Test
    void createRefreshToken_withValidUserId_returnsSavedToken() {
        String username = "test-user";
        User user = User.builder().id(1L).username(username).build();
        Instant now = Instant.now();
        RefreshToken refreshToken = RefreshToken.builder()
                .user(user)
                .expiryDate(now.plusMillis(86400000))
                .token("generated-refresh-jwt")
                .build();

        when(userRepository.findByUsername(username)).thenReturn(Optional.of(user));
        when(jwtUtil.generateToken(eq(username), eq(86400000L), eq("refresh"), any())).thenReturn("generated-refresh-jwt");
        lenient().when(refreshTokenRepository.save(any(RefreshToken.class))).thenReturn(refreshToken);

        RefreshToken result = refreshTokenService.createRefreshToken(username);

        assertNotNull(result);
        assertEquals("generated-refresh-jwt", result.getToken());
        assertEquals(user, result.getUser());
        verify(userRepository).findByUsername(username);
        verify(jwtUtil).generateToken(eq(username), eq(86400000L), eq("refresh"), any());
        assertNotNull(result.getToken());
    }

    @Test
    void createRefreshToken_withInvalidUserId_throws() {
        String username = "test-username";

        when(userRepository.findByUsername(username)).thenReturn(Optional.empty());

        com.mikkytrionze.auth.common.application.exception.ApiException exception = assertThrows(
                com.mikkytrionze.auth.common.application.exception.ApiException.class,
                () -> refreshTokenService.createRefreshToken(username)
        );
        // T094 (019; FR-015): unknown users share the exact non-disclosing
        // 401 INVALID_CREDENTIALS shape as every other refresh denial, with a
        // no-existence audit row.
        assertEquals("INVALID_CREDENTIALS", exception.getCode());
        assertEquals("Invalid credentials", exception.getMessage());
        assertEquals(401, exception.getStatus().value());
        verify(userRepository).findByUsername(username);
        verify(auditLogService).record(eq("AUTH_REFRESH"), eq("USER"), isNull(), eq("DENIED"), eq("INVALID_CREDENTIALS"), isNull(), isNull(), any(), any(), any(), any());
        verify(refreshTokenRepository, never()).save(any());
    }

    @Test
    void isTokenExpired_withExpiredToken_returnsTrue() {
        RefreshToken expiredToken = RefreshToken.builder()
                .expiryDate(Instant.now().minusMillis(1000))
                .build();

        assertTrue(refreshTokenService.isTokenExpired(expiredToken));
    }

    @Test
    void isTokenExpired_withNonExpiredToken_returnsFalse() {
        RefreshToken validToken = RefreshToken.builder()
                .expiryDate(Instant.now().plusMillis(100000))
                .build();

        assertFalse(refreshTokenService.isTokenExpired(validToken));
    }

    @Test
    void getRefreshToken_reuseDetected_revokesFamilyAndThrows401() {
        User user = User.builder().id(1L).username("test-user").accountStatus(AccountStatus.ACTIVE).permissionEpoch(0L).roles(Set.of()).build();
        RefreshToken revoked = RefreshToken.builder().user(user).token("old").expiryDate(Instant.now().plusMillis(100000)).build();
        revoked.setFamilyId("fam1"); revoked.setTokenJti("jti1"); revoked.setRotatedAt(Instant.now()); revoked.setRevokedAt(Instant.now());
        RefreshToken sibling = RefreshToken.builder().user(user).token("sib").expiryDate(Instant.now().plusMillis(100000)).build();
        sibling.setFamilyId("fam1"); sibling.setTokenJti("jti2");
        when(refreshTokenRepository.findByTokenForUpdate("old")).thenReturn(Optional.of(revoked));
        when(refreshTokenRepository.findByFamilyIdAndRevokedAtIsNull("fam1"))
                .thenReturn(java.util.List.of(sibling));

        com.mikkytrionze.auth.common.application.exception.ApiException ex = assertThrows(com.mikkytrionze.auth.common.application.exception.ApiException.class,
                () -> refreshTokenService.getRefreshToken(new RefreshTokenRequest("old")));
        assertEquals(401, ex.getStatus().value());
        // T094 (019; FR-015): reuse shares the exact non-disclosing 401
        // INVALID_CREDENTIALS shape as every other refresh denial; the audit
        // row carries no token/user-existence signal while the family is still
        // revoked fail-closed.
        assertEquals("INVALID_CREDENTIALS", ex.getCode());
        assertEquals("Invalid credentials", ex.getMessage());
        verify(refreshTokenRepository, atLeastOnce()).save(sibling);
        verify(auditLogService).record(eq("AUTH_REFRESH"), eq("USER"), isNull(), eq("DENIED"), eq("INVALID_CREDENTIALS"), isNull(), isNull(), any(), any(), any(), any());
    }

    @Test
    void getRefreshToken_rotatesTokenAndReturnsNewAccessRefreshPair() {
        User user = User.builder().id(1L).username("test-user").accountStatus(AccountStatus.ACTIVE).permissionEpoch(2L).roles(Set.of()).build();
        RefreshToken storedToken = RefreshToken.builder().user(user).token("valid-refresh-jwt").expiryDate(Instant.now().plusMillis(100000)).build();
        storedToken.setFamilyId("fam1"); storedToken.setTokenJti("jti1");
        when(refreshTokenRepository.findByTokenForUpdate("valid-refresh-jwt")).thenReturn(Optional.of(storedToken));
        when(userRepository.findByUsername("test-user")).thenReturn(Optional.of(user));
        when(jwtUtil.generateToken(eq("test-user"), eq(900000L), eq("access"), any())).thenReturn("new-access-token");
        when(jwtUtil.generateToken(eq("test-user"), eq(86400000L), eq("refresh"), any())).thenReturn("new-refresh-token");

        RefreshTokenResponse result = refreshTokenService.getRefreshToken(new RefreshTokenRequest("valid-refresh-jwt"));

        assertEquals("new-access-token", result.getAccessToken());
        assertEquals("new-refresh-token", result.getRefreshToken());
        assertEquals(2L, result.getPermissionsVersion());
        assertNotNull(storedToken.getRotatedAt());
        assertNotNull(storedToken.getRevokedAt());
        assertEquals("ROTATED", storedToken.getRevocationReason());
        assertNotNull(storedToken.getReplacedByJti());
        verify(refreshTokenRepository, atLeast(2)).save(any(RefreshToken.class));
    }

    @Test
    void getRefreshToken_whenAccountNotActive_throwsNotEligible() {
        User user = User.builder().id(1L).username("test-user").accountStatus(AccountStatus.DISABLED).permissionEpoch(0L).roles(Set.of()).build();
        RefreshToken storedToken = RefreshToken.builder().user(user).token("valid-refresh-jwt").expiryDate(Instant.now().plusMillis(100000)).build();
        storedToken.setFamilyId("fam1"); storedToken.setTokenJti("jti1");
        when(refreshTokenRepository.findByTokenForUpdate("valid-refresh-jwt")).thenReturn(Optional.of(storedToken));

        // T089 (019; FR-015): ineligible accounts share the exact
        // non-disclosing 401 INVALID_CREDENTIALS shape as every other
        // refresh denial; the audit row carries no username-existence signal.
        com.mikkytrionze.auth.common.application.exception.ApiException ex = assertThrows(com.mikkytrionze.auth.common.application.exception.ApiException.class,
                () -> refreshTokenService.getRefreshToken(new RefreshTokenRequest("valid-refresh-jwt")));
        assertEquals(401, ex.getStatus().value());
        assertEquals("INVALID_CREDENTIALS", ex.getCode());
        assertEquals("Invalid credentials", ex.getMessage());
        verify(auditLogService).record(eq("AUTH_REFRESH"), eq("USER"), isNull(), eq("DENIED"), eq("INVALID_CREDENTIALS"), isNull(), isNull(), any(), any(), any(), any());
    }

    // ---------------------------------------------------------------
    // US2/T055: refresh re-derives state, preserves gates, honors 429
    // ---------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void getRefreshToken_reDerivesGatedStateFromDatabaseInsteadOfTheStoredToken() {
        User staleSnapshot = User.builder().id(1L).username("test-user").accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L).mustChangePassword(false).credentialStateVersion(0L).roles(Set.of()).build();
        User databaseState = User.builder().id(1L).username("test-user").accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(2L).mustChangePassword(true).credentialStateVersion(5L).roles(Set.of()).build();
        RefreshToken storedToken = RefreshToken.builder().user(staleSnapshot).token("valid-refresh-jwt")
                .expiryDate(Instant.now().plusMillis(100_000)).build();
        storedToken.setFamilyId("fam1");
        storedToken.setTokenJti("jti1");

        when(refreshTokenRepository.findByTokenForUpdate("valid-refresh-jwt")).thenReturn(Optional.of(storedToken));
        when(userRepository.findByUsername("test-user")).thenReturn(Optional.of(databaseState));
        when(credentialLifecycleService.evaluate(eq(databaseState), any(Instant.class)))
                .thenReturn(new com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialEvaluation(
                        com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialState.TEMPORARY,
                        true, false, false, true, java.util.List.of("PASSWORD")));
        when(jwtUtil.generateToken(eq("test-user"), anyLong(), eq("access"), any())).thenReturn("new-access-token");
        when(jwtUtil.generateToken(eq("test-user"), anyLong(), eq("refresh"), any())).thenReturn("new-refresh-token");

        RefreshTokenResponse result = refreshTokenService.getRefreshToken(
                new RefreshTokenRequest("valid-refresh-jwt"));

        assertNotNull(result.getSecurityState());
        assertTrue(result.getSecurityState().mustChangePassword());
        assertEquals(Boolean.TRUE, result.getMustChangePassword());
        assertEquals("TEMPORARY", result.getSecurityState().credentialState());
        assertEquals(java.util.List.of("PASSWORD"), result.getSecurityState().onboardingMissing());
        assertEquals(5L, result.getSecurityState().credentialEpoch());
        verify(credentialLifecycleService).assertCanAuthenticate(eq(databaseState), any(Instant.class));

        org.mockito.ArgumentCaptor<java.util.Map<String, Object>> claims =
                org.mockito.ArgumentCaptor.forClass(java.util.Map.class);
        verify(jwtUtil).generateToken(eq("test-user"), anyLong(), eq("access"), claims.capture());
        assertEquals(Boolean.TRUE, claims.getValue().get("must_change_password"));
        assertEquals(Boolean.TRUE, claims.getValue().get("onboarding_required"));
        assertEquals(java.util.List.of("PASSWORD"), claims.getValue().get("onboarding_missing"));
        assertEquals("TEMPORARY", claims.getValue().get("cred_state"));
        assertEquals(5L, claims.getValue().get("cred_epoch"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void getRefreshToken_afterRotationIssuesCleanClaims() {
        User user = User.builder().id(1L).username("test-user").accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(2L).mustChangePassword(false).credentialStateVersion(6L).roles(Set.of()).build();
        RefreshToken storedToken = RefreshToken.builder().user(user).token("valid-refresh-jwt")
                .expiryDate(Instant.now().plusMillis(100_000)).build();
        storedToken.setFamilyId("fam1");
        storedToken.setTokenJti("jti1");

        when(refreshTokenRepository.findByTokenForUpdate("valid-refresh-jwt")).thenReturn(Optional.of(storedToken));
        when(userRepository.findByUsername("test-user")).thenReturn(Optional.of(user));
        when(jwtUtil.generateToken(eq("test-user"), anyLong(), eq("access"), any())).thenReturn("new-access-token");
        when(jwtUtil.generateToken(eq("test-user"), anyLong(), eq("refresh"), any())).thenReturn("new-refresh-token");

        RefreshTokenResponse result = refreshTokenService.getRefreshToken(
                new RefreshTokenRequest("valid-refresh-jwt"));

        assertFalse(result.getSecurityState().mustChangePassword());
        assertFalse(result.getSecurityState().onboardingRequired());
        assertEquals(java.util.List.of(), result.getSecurityState().onboardingMissing());
        assertEquals("ACTIVE", result.getSecurityState().credentialState());
        assertEquals(Boolean.FALSE, result.getMustChangePassword());

        org.mockito.ArgumentCaptor<java.util.Map<String, Object>> claims =
                org.mockito.ArgumentCaptor.forClass(java.util.Map.class);
        verify(jwtUtil).generateToken(eq("test-user"), anyLong(), eq("access"), claims.capture());
        assertEquals(Boolean.FALSE, claims.getValue().get("must_change_password"));
        assertEquals(Boolean.FALSE, claims.getValue().get("onboarding_required"));
        assertEquals(java.util.List.of(), claims.getValue().get("onboarding_missing"));
        assertEquals("ACTIVE", claims.getValue().get("cred_state"));
        assertEquals(6L, claims.getValue().get("cred_epoch"));
        assertEquals(1, claims.getValue().get("sec_state_v"));
    }

    @Test
    void getRefreshToken_whenLifecycleExpired_mapsTo401InvalidCredentials() {
        // T108 (019; FR-015): the unwrapped assertCanAuthenticate lifecycle
        // denials (AUTH_TEMPORARY_CREDENTIAL_EXPIRED / AUTH_ACCOUNT_NOT_ELIGIBLE)
        // never leak to the wire — refresh shares the exact non-disclosing 401
        // INVALID_CREDENTIALS shape while the audit row keeps the internal reason.
        User user = User.builder().id(2L).username("expired-user").accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L).roles(Set.of()).build();
        RefreshToken storedToken = RefreshToken.builder().user(user).token("expiring-refresh-jwt")
                .expiryDate(Instant.now().plusMillis(100000)).build();
        storedToken.setFamilyId("fam-exp");
        storedToken.setTokenJti("jti-exp");
        when(refreshTokenRepository.findByTokenForUpdate("expiring-refresh-jwt")).thenReturn(Optional.of(storedToken));
        when(userRepository.findByUsername("expired-user")).thenReturn(Optional.of(user));
        doThrow(new com.mikkytrionze.auth.common.application.exception.ApiException(
                org.springframework.http.HttpStatus.UNAUTHORIZED, "AUTH_TEMPORARY_CREDENTIAL_EXPIRED",
                "The temporary credential has expired"))
                .when(credentialLifecycleService).assertCanAuthenticate(eq(user), any(Instant.class));

        com.mikkytrionze.auth.common.application.exception.ApiException ex = assertThrows(
                com.mikkytrionze.auth.common.application.exception.ApiException.class,
                () -> refreshTokenService.getRefreshToken(new RefreshTokenRequest("expiring-refresh-jwt")));

        assertEquals(401, ex.getStatus().value());
        assertEquals("INVALID_CREDENTIALS", ex.getCode());
        assertEquals("Invalid credentials", ex.getMessage());
        verify(auditLogService).record(eq("AUTH_REFRESH"), eq("USER"), isNull(), eq("DENIED"),
                eq("CREDENTIAL_EXPIRED_DENIED"), isNull(), isNull(), any(), any(), any(), any());
        verify(jwtUtil, never()).generateToken(any(), anyLong(), any(), any());
    }

    @Test
    void getRefreshToken_whenLifecycleNotEligible_mapsTo401InvalidCredentials() {
        // T108 (019; FR-015): same mapping for AUTH_ACCOUNT_NOT_ELIGIBLE on
        // refresh — wire INVALID_CREDENTIALS, audit keeps ACCOUNT_NOT_ELIGIBLE.
        User user = User.builder().id(3L).username("ineligible-user").accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L).roles(Set.of()).build();
        RefreshToken storedToken = RefreshToken.builder().user(user).token("ineligible-refresh-jwt")
                .expiryDate(Instant.now().plusMillis(100000)).build();
        storedToken.setFamilyId("fam-inelig");
        storedToken.setTokenJti("jti-inelig");
        when(refreshTokenRepository.findByTokenForUpdate("ineligible-refresh-jwt")).thenReturn(Optional.of(storedToken));
        when(userRepository.findByUsername("ineligible-user")).thenReturn(Optional.of(user));
        doThrow(new com.mikkytrionze.auth.common.application.exception.ApiException(
                org.springframework.http.HttpStatus.UNAUTHORIZED, "AUTH_ACCOUNT_NOT_ELIGIBLE",
                "Account is not eligible"))
                .when(credentialLifecycleService).assertCanAuthenticate(eq(user), any(Instant.class));

        com.mikkytrionze.auth.common.application.exception.ApiException ex = assertThrows(
                com.mikkytrionze.auth.common.application.exception.ApiException.class,
                () -> refreshTokenService.getRefreshToken(new RefreshTokenRequest("ineligible-refresh-jwt")));

        assertEquals(401, ex.getStatus().value());
        assertEquals("INVALID_CREDENTIALS", ex.getCode());
        assertEquals("Invalid credentials", ex.getMessage());
        verify(auditLogService).record(eq("AUTH_REFRESH"), eq("USER"), isNull(), eq("DENIED"),
                eq("ACCOUNT_NOT_ELIGIBLE"), isNull(), isNull(), any(), any(), any(), any());
        verify(jwtUtil, never()).generateToken(any(), anyLong(), any(), any());
    }

    @Test
    void getRefreshToken_whenRateLimited_returns429WithoutNewTokenOrStateChange() {
        doThrow(new com.mikkytrionze.auth.common.application.exception.ApiException(
                org.springframework.http.HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                "Too many requests", java.util.Map.of("retryAfterSeconds", 900)))
                .when(rateLimitService).checkSignIn(anyString(), anyString());

        com.mikkytrionze.auth.common.application.exception.ApiException ex = assertThrows(
                com.mikkytrionze.auth.common.application.exception.ApiException.class,
                () -> refreshTokenService.getRefreshToken(new RefreshTokenRequest("valid-refresh-jwt")));

        assertEquals(429, ex.getStatus().value());
        assertEquals("RATE_LIMITED", ex.getCode());
        assertEquals(900, ex.getDetails().get("retryAfterSeconds"));
        verify(refreshTokenRepository, never()).findByTokenForUpdate(anyString());
        verify(refreshTokenRepository, never()).save(any());
        // T095 (019; FR-012/FR-014): the fail-closed 429 keeps Retry-After,
        // changes no state, and records exactly one rate_limited audit row at
        // this layer (the limiter itself writes no row).
        verify(auditLogService).record(eq("AUTH_REFRESH"), eq("USER"), isNull(), eq("DENIED"), eq("RATE_LIMITED"), isNull(), isNull(), any(), any(), any(), any());
        verify(jwtUtil, never()).generateToken(any(), anyLong(), any(), any());
    }

    @Test
    void getRefreshToken_lockTimeoutOnLiveToken_revokesFamilyAndThrows401() {
        // T174 (019; Odin H2) — the winner still holds the row lock: the
        // timeout is treated exactly like reuse (revoke the family, generic
        // 401), never by minting a second successor.
        User user = User.builder().id(1L).username("test-user").accountStatus(AccountStatus.ACTIVE).permissionEpoch(0L).roles(Set.of()).build();
        RefreshToken contended = RefreshToken.builder().user(user).token("contended-refresh-jwt").expiryDate(Instant.now().plusMillis(100000)).build();
        contended.setFamilyId("fam9"); contended.setTokenJti("jti9");
        RefreshToken sibling = RefreshToken.builder().user(user).token("sibling-refresh-jwt").expiryDate(Instant.now().plusMillis(100000)).build();
        sibling.setFamilyId("fam9"); sibling.setTokenJti("jti9-sib");
        when(refreshTokenRepository.findByTokenForUpdate("contended-refresh-jwt"))
                .thenThrow(new jakarta.persistence.LockTimeoutException("H2 lock timeout"));
        when(refreshTokenRepository.findByToken("contended-refresh-jwt")).thenReturn(Optional.of(contended));
        when(refreshTokenRepository.findByFamilyIdAndRevokedAtIsNull("fam9"))
                .thenReturn(java.util.List.of(sibling));

        com.mikkytrionze.auth.common.application.exception.ApiException ex = assertThrows(
                com.mikkytrionze.auth.common.application.exception.ApiException.class,
                () -> refreshTokenService.getRefreshToken(new RefreshTokenRequest("contended-refresh-jwt")));

        assertEquals(401, ex.getStatus().value());
        assertEquals("INVALID_CREDENTIALS", ex.getCode());
        assertEquals("Invalid credentials", ex.getMessage());
        assertNotNull(sibling.getRevokedAt(), "lock-timeout must revoke the contended family fail-closed");
        assertEquals("REUSE_DETECTED", sibling.getRevocationReason());
        verify(refreshTokenRepository).save(sibling);
        verify(auditLogService).record(eq("AUTH_REFRESH"), eq("USER"), isNull(), eq("DENIED"), eq("INVALID_CREDENTIALS"), isNull(), isNull(), any(), any(), any(), any());
        verify(jwtUtil, never()).generateToken(any(), anyLong(), any(), any());
    }

    @Test
    void getRefreshToken_lockTimeoutOnUnknownToken_throws401WithoutRevoke() {
        // T174 (019; Odin H2) — lock timeout with no committed row behind it:
        // still a generic 401, with nothing to revoke.
        when(refreshTokenRepository.findByTokenForUpdate("ghost-refresh-jwt"))
                .thenThrow(new org.springframework.dao.PessimisticLockingFailureException("store contention"));
        when(refreshTokenRepository.findByToken("ghost-refresh-jwt")).thenReturn(Optional.empty());

        com.mikkytrionze.auth.common.application.exception.ApiException ex = assertThrows(
                com.mikkytrionze.auth.common.application.exception.ApiException.class,
                () -> refreshTokenService.getRefreshToken(new RefreshTokenRequest("ghost-refresh-jwt")));

        assertEquals(401, ex.getStatus().value());
        assertEquals("INVALID_CREDENTIALS", ex.getCode());
        verify(refreshTokenRepository, never()).save(any());
        verify(auditLogService).record(eq("AUTH_REFRESH"), eq("USER"), isNull(), eq("DENIED"), eq("INVALID_CREDENTIALS"), isNull(), isNull(), any(), any(), any(), any());
        verify(jwtUtil, never()).generateToken(any(), anyLong(), any(), any());
    }
}
