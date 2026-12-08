package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.application.service.AuditLogService;
import com.mikkytrionze.auth.common.infrastructure.config.AuthPolicyConstants;
import com.mikkytrionze.auth.user.api.request.SignInRequest;
import com.mikkytrionze.auth.user.api.request.SignOutRequest;
import com.mikkytrionze.auth.user.api.response.SecurityState;
import com.mikkytrionze.auth.user.api.response.SignInResponse;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialEvaluation;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.RefreshToken;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.RefreshTokenRepository;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.auth.user.domain.service.AuthService;
import com.mikkytrionze.auth.user.domain.service.RefreshTokenService;
import com.mikkytrionze.auth.user.domain.service.TokenBlacklistService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final AuthenticationManager authenticationManager;
    private final JwtUtil jwtUtil;
    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenBlacklistService tokenBlacklistService;
    private final RefreshTokenService refreshTokenService;
    private final RateLimitService rateLimitService;
    private final AuditLogService auditLogService;
    private final CredentialLifecycleService credentialLifecycleService;
    private final PhoneNumberNormalizer phoneNumberNormalizer;

    @Value("${auth.access-token.ttl-minutes:15}")
    private long accessTtlMinutes;

    @Override
    public SignInResponse authenticateUser(SignInRequest signInRequest) {
        HttpServletRequest req = currentRequest();
        String ip = req != null ? req.getRemoteAddr() : "unknown";
        String ua = req != null ? req.getHeader("User-Agent") : null;
        String rawUsername = signInRequest == null ? null : signInRequest.getUsername();
        String rawPassword = signInRequest == null ? null : signInRequest.getPassword();
        String canonicalUsername = resolveCanonicalUsername(rawUsername);
        // T086/T095 (019; FR-012/FR-014/FR-015): A3 runs through the 019 member
        // limiter — per-principal plus per-source Redis buckets, fail-closed
        // 429 with Retry-After and no state change — never the fail-open common
        // limiter. The limiter itself writes no audit row (Redis counters
        // only); this layer records exactly one rate_limited row on denial,
        // mirroring A1/A2 in FirstLoginController.
        try {
            rateLimitService.checkSignIn(
                    canonicalUsername.isBlank() ? "unknown" : canonicalUsername, ip);
        } catch (ApiException limited) {
            // The row carries no username-existence signal: no member
            // reference, matching the contract §5.6 "time and source" shape.
            auditLogService.record("AUTH_SIGN_IN", "USER", null, "DENIED", "RATE_LIMITED", null, null, null, null, ip, ua);
            throw limited;
        }

        // T031 (019 US1; auth-contract §5.4) — blank fields never reach credential
        // comparison. They fail closed with 422 VALIDATION_FAILED plus a violation
        // list, mirroring the A1/A2 ordering in FirstLoginController (rate-limit
        // first, then blanks, then guards and credential comparison).
        List<String> missing = new ArrayList<>();
        if (rawUsername == null || rawUsername.isBlank()) {
            missing.add("USERNAME_REQUIRED");
        }
        if (rawPassword == null || rawPassword.isBlank()) {
            missing.add("PASSWORD_REQUIRED");
        }
        if (!missing.isEmpty()) {
            // T125 (019; FR-015; auth-contract §5.6): the validation row keeps
            // IP/source but nulls the presented username — recording raw input
            // would leak an account-existence signal (and untrusted log input).
            auditLogService.record("AUTH_SIGN_IN", "USER", null, "DENIED", "VALIDATION_FAILED", null, null, null, null, ip, ua);
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                    "The request is not valid", validationDetails(missing));
        }

        try {
            User knownAccount = userRepository.findByUsername(canonicalUsername).orElse(null);
            if (knownAccount != null && knownAccount.getAccountStatus() != AccountStatus.ACTIVE) {
                // T083 (019; FR-015; auth-contract §5.4): non-disclosing.
                // Disabled, suspended, locked, and deleted accounts share the
                // exact 401 INVALID_CREDENTIALS shape and message as unknown
                // usernames and wrong passwords, and the audit row carries no
                // username-existence signal.
                auditLogService.record("AUTH_SIGN_IN", "USER", null, "DENIED", "INVALID_CREDENTIALS", null, null, null, null, ip, ua);
                throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                        "Invalid credentials");
            }

            UserDetails userDetails = (UserDetails) authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(canonicalUsername, signInRequest.getPassword())
            ).getPrincipal();
            User user = userRepository.findByUsername(userDetails.getUsername())
                    .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials"));

            // Single source of truth: the lifecycle service owns eligibility and expiry.
            // T108 (019; FR-015): lifecycle denials never leak to the wire. Both
            // AUTH_TEMPORARY_CREDENTIAL_EXPIRED and AUTH_ACCOUNT_NOT_ELIGIBLE map
            // to the exact non-disclosing 401 INVALID_CREDENTIALS shape and message
            // shared by unknown usernames and wrong passwords. The audit row keeps
            // the internal reason code (CREDENTIAL_EXPIRED_DENIED vs
            // ACCOUNT_NOT_ELIGIBLE) for forensics, with no username-existence
            // signal (T125: member ref/username nulled, IP/source kept).
            try {
                credentialLifecycleService.assertCanAuthenticate(user, Instant.now());
            } catch (ApiException denied) {
                String reason = "AUTH_TEMPORARY_CREDENTIAL_EXPIRED".equals(denied.getCode())
                        ? "CREDENTIAL_EXPIRED_DENIED"
                        : "ACCOUNT_NOT_ELIGIBLE";
                auditLogService.record("AUTH_SIGN_IN", "USER", null, "DENIED",
                        reason, null, null, null, null, ip, ua);
                throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                        "Invalid credentials");
            }

            CredentialEvaluation evaluation = credentialLifecycleService.evaluate(user, Instant.now());
            // T107 (019; auth-contract §5.4): rotation-pending accounts are NOT
            // denied here. A3 returns a gated 200 session (rotationRequired: true,
            // limited claims); the authoritative 403 ROTATION_REQUIRED gate stays
            // enforced by the filters on every protected route (contract §2.3).
            Set<String> authorities = userDetails.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
            Map<String, Object> claims = new HashMap<>();
            claims.put("authorities", authorities);
            claims.put("is_mobile", Boolean.TRUE.equals(signInRequest.getIsMobileAuthentication()));
            claims.put("perm_epoch", user.getPermissionEpoch());
            claims.put("uid", user.getId());
            claims.putAll(securityClaims(user, evaluation));
            long ttlMs = java.time.Duration.ofMinutes(accessTtlMinutes).toMillis();
            String access = jwtUtil.generateToken(userDetails.getUsername(), ttlMs, "access", claims);
            String refresh = refreshTokenService.createRefreshToken(userDetails.getUsername()).getToken();
            auditLogService.record("AUTH_SIGN_IN", "USER", String.valueOf(user.getId()), "SUCCESS", null, user.getId(), user.getUsername(), null, null, ip, ua);
            return SignInResponse.builder()
                    .accessToken(access)
                    .refreshToken(refresh)
                    .tokenType("Bearer")
                    .expiresIn(ttlMs / AuthPolicyConstants.MILLIS_PER_SECOND)
                    .permissionsVersion(user.getPermissionEpoch())
                    .securityState(toSecurityState(user, evaluation))
                    .mustChangePassword(evaluation.rotationRequired())
                    .rotationRequired(evaluation.rotationRequired())
                    .build();
        } catch (ApiException e) {
            throw e;
        } catch (AuthenticationException e) {
            // T125 (019; FR-015; auth-contract §5.6): the bad-credentials row
            // nulls the presented username (unknown vs wrong-password inputs
            // stay indistinguishable in audit), keeping IP/source only.
            auditLogService.record("AUTH_SIGN_IN", "USER", null, "DENIED", "INVALID_CREDENTIALS", null, null, null, null, ip, ua);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials");
        }
    }

    /**
     * T031 (019 US1; auth-contract §5.4) — 422 violation list shaped exactly
     * like the A1/A2 responses in {@code FirstLoginController}: one
     * {@code {code, message}} entry per missing field under
     * {@code details.violations}.
     */
    static Map<String, Object> validationDetails(List<String> violations) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("violations", violations.stream()
                .map(code -> Map.of("code", code, "message", messageFor(code)))
                .toList());
        return details;
    }

    private static String messageFor(String code) {
        return switch (code) {
            case "USERNAME_REQUIRED" -> "Username is required";
            case "PASSWORD_REQUIRED" -> "Password is required";
            default -> "The request is not valid";
        };
    }

    /** Canonical phone/email lookup, preserving exact legacy usernames when possible. */
    private String resolveCanonicalUsername(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        try {
            String normalized = phoneNumberNormalizer.normalize(trimmed);
            if (!normalized.isBlank()) return normalized;
        } catch (IllegalArgumentException ignored) {
            // Not a phone number: fall through to exact/lower-case lookup.
        }
        if (userRepository.findByUsername(trimmed).isPresent()) return trimmed;
        return trimmed.toLowerCase(Locale.ROOT);
    }

    static Map<String, Object> securityClaims(User user, CredentialEvaluation evaluation) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(SecurityState.CLAIM_MUST_CHANGE_PASSWORD, evaluation.rotationRequired());
        claims.put(SecurityState.CLAIM_ONBOARDING_REQUIRED, evaluation.onboardingRequired());
        claims.put(SecurityState.CLAIM_ONBOARDING_MISSING, evaluation.onboardingMissing());
        claims.put(SecurityState.CLAIM_CREDENTIAL_STATE, evaluation.credentialState().name());
        claims.put(SecurityState.CLAIM_CREDENTIAL_EPOCH, user.getCredentialStateVersion());
        claims.put(SecurityState.CLAIM_SECURITY_STATE_VERSION, SecurityState.SECURITY_STATE_VERSION);
        return claims;
    }

    static SecurityState toSecurityState(User user, CredentialEvaluation evaluation) {
        return new SecurityState(
                evaluation.rotationRequired(),
                evaluation.onboardingRequired(),
                evaluation.onboardingMissing(),
                evaluation.credentialState().name(),
                user.getCredentialStateVersion());
    }

    @Override
    public Boolean logOutUser(SignOutRequest signOutRequest) {
        HttpServletRequest req = currentRequest();
        String ip = req != null ? req.getRemoteAddr() : "unknown";
        String ua = req != null ? req.getHeader("User-Agent") : null;
        if (signOutRequest.getAccessToken() != null && !signOutRequest.getAccessToken().isBlank()) {
            // T180 (019; Odin M3) — logout is all-or-nothing. The access-token
            // blacklist write and the refresh-token revocation below must both
            // happen: revoking the refresh token while the access token stays
            // usable would leave a live session behind a "successful" logout.
            // Any blacklist failure therefore throws 503 (with Retry-After so
            // the client retries the whole logout) BEFORE the refresh token
            // is touched — the caller retries, and either both legs complete
            // or neither does.
            try {
                String jti = jwtUtil.getTokenIdFromToken(signOutRequest.getAccessToken());
                long expirationTimeMs = jwtUtil.getExpirationFromToken(signOutRequest.getAccessToken());
                long ttlMs = expirationTimeMs - System.currentTimeMillis();
                if (ttlMs > 0) tokenBlacklistService.blacklist(jti, ttlMs);
            } catch (Exception e) {
                log.warn("Failed to blacklist access token on logout, failing closed: {}", e.getMessage());
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                        "Sign-out is temporarily unavailable. Please try again.",
                        Map.of("retryAfterSeconds", 30));
            }
        }
        Optional<RefreshToken> refreshToken = refreshTokenRepository.findByToken(signOutRequest.getRefreshToken());
        if (refreshToken.isPresent()) {
            RefreshToken token = refreshToken.get();
            token.setRevokedAt(java.time.Instant.now());
            token.setRevocationReason("LOGOUT");
            refreshTokenRepository.save(token);
            auditLogService.record("AUTH_SIGN_OUT", "USER", String.valueOf(token.getUser().getId()), "SUCCESS", null, token.getUser().getId(), token.getUser().getUsername(), null, null, ip, ua);
            return true;
        }
        // T159 (019; FR-015) — scope note: sign-out unknown-token stays the
        // pre-019 surface `400 AUTH_INVALID_REFRESH_TOKEN` (not the 019
        // refresh `401 INVALID_CREDENTIALS` shape). Sign-out predates 019 and
        // its wire code is pinned by pre-019 consumers, so it is retained
        // unchanged under the additive-only rule; FR-015 non-disclosure for
        // 019 applies to A1/A2/A3/refresh. Pinned by
        // AuthServiceImplTest.logOutUser_withNonExistentToken_throws.
        throw new ApiException(HttpStatus.BAD_REQUEST, "AUTH_INVALID_REFRESH_TOKEN", "Invalid refresh token");
    }

    private HttpServletRequest currentRequest() {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes sra) return sra.getRequest();
        return null;
    }
}
