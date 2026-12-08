package com.mikkytrionze.auth.user.api;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.user.api.request.FirstLoginChangePasswordRequest;
import com.mikkytrionze.auth.user.api.request.FirstLoginRequest;
import com.mikkytrionze.auth.user.api.response.FirstLoginResponse;
import com.mikkytrionze.auth.user.api.response.RotationResponse;
import com.mikkytrionze.auth.user.api.response.SecurityState;
import com.mikkytrionze.auth.user.application.service.CredentialAuditService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService.PasswordIdentity;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * T030 (019 US1) — Operations A1 (first login) and A2 (forced rotation).
 *
 * <p>All state and policy rules are owned by {@link TemporaryCredentialService}
 * (expiry, single-use, recovery) and {@link CredentialLifecycleService}
 * (single-winner rotation, epoch bump, session cut-off); this controller only
 * orchestrates the call and maps the stable guard codes straight to the
 * {@code contracts/auth-contract.md} sections 3–4 wire responses. No step-up
 * is permitted because a gated account cannot yet obtain one.
 *
 * <p>Ordering per endpoint is rate-limit first (fail-closed {@code 429} plus
 * {@code Retry-After}, no state change except the rate-limit audit row), then
 * blank-field validation ({@code 422 VALIDATION_FAILED} with violation list),
 * then guards and credential comparison with non-disclosing errors. Every
 * attempt writes exactly one {@code auth.rotation.*}/{@code auth.first_login.*}
 * outcome row here at the controller level (auth-contract &sect;3.6 and
 * &sect;4.6; FR-016/FR-017): the lifecycle service records no
 * rotation-outcome rows, so the two layers can never double-record. A
 * successful A2 additionally writes exactly one {@code AUTH_SESSION_CUTOFF}
 * session-revocation row via the session-cutoff service (2 rows total on
 * success: 1 outcome + 1 revocation); the cutoff row is expected security
 * evidence and must never be suppressed.
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/auth/first-login")
public class FirstLoginController {

    private static final String GENERIC_CREDENTIALS_MESSAGE = "Invalid credentials";

    private final UserRepository userRepository;
    private final UserLookupService userLookupService;
    private final TemporaryCredentialService temporaryCredentialService;
    private final CredentialLifecycleService credentialLifecycleService;
    private final CredentialAuditService credentialAuditService;
    private final PasswordPolicyService passwordPolicyService;
    private final PasswordEncoder passwordEncoder;
    private final RateLimitService rateLimitService;
    private final PhoneNumberNormalizer phoneNumberNormalizer;
    private final JwtUtil jwtUtil;
    private final RefreshTokenService refreshTokenService;

    @Value("${auth.access-token.ttl-minutes:15}")
    private long accessTtlMinutes;

    /**
     * A1 — first login with username plus temporary password. Returns a
     * limited session ({@code rotationRequired: true},
     * {@code credentialState: TEMPORARY}) that reaches only the rotation
     * operation; every other backend call stays gated.
     */
    @PostMapping
    public ResponseEntity<FirstLoginResponse> firstLogin(
            @RequestBody(required = false) FirstLoginRequest request,
            HttpServletRequest httpRequest) {
        Instant now = Instant.now();
        String source = sourceOf(httpRequest);
        String presented = request == null || request.username() == null ? "" : request.username().trim();
        String temporaryPassword = request == null ? null : request.temporaryPassword();
        try {
            // T188 (019; Odin L1) — the principal key is lower-cased so the
            // same account shares one bucket regardless of presented case
            // ("User" vs "user"), matching the lower-casing lookup below.
            rateLimitService.checkRotation(presented.isBlank() ? "unknown" : canonicalCandidate(presented).toLowerCase(Locale.ROOT), source);
        } catch (ApiException limited) {
            credentialAuditService.record("auth.first_login.rate_limited", null, "DENIED",
                    "RATE_LIMITED", null, null);
            throw limited;
        }

        List<String> missing = new ArrayList<>();
        if (presented.isBlank()) {
            missing.add("USERNAME_REQUIRED");
        }
        if (temporaryPassword == null || temporaryPassword.isBlank()) {
            missing.add("TEMPORARY_PASSWORD_REQUIRED");
        }
        if (!missing.isEmpty()) {
            credentialAuditService.record("auth.first_login.validation_failed", null, "DENIED",
                    "VALIDATION_FAILED", null, null);
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                    "The request is not valid", policyDetails(missing));
        }

        User user = lookup(presented);
        if (user == null || user.getAccountStatus() != AccountStatus.ACTIVE) {
            // Non-disclosing: unknown, disabled, and wrong-password failures share
            // one 401 shape and message, and the audit row carries no
            // username-existence signal.
            credentialAuditService.record("auth.first_login.denied", null, "DENIED",
                    "INVALID_CREDENTIALS", null, null);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                    GENERIC_CREDENTIALS_MESSAGE);
        }
        try {
            temporaryCredentialService.assertFirstLoginAllowed(user, now);
        } catch (ApiException guard) {
            // T189 (019; Odin L2) — documented expired-password oracle parity,
            // pinned by ExpiredPasswordParityTest (auth-contract &sect;3.4 vs
            // &sect;4.4). A1 deliberately surfaces expiry distinctly as
            // 401 TEMPORARY_PASSWORD_EXPIRED so holders know to seek admin
            // reprovisioning (R-02 recovery UX), while A2/A3/refresh collapse
            // the same state into generic 401 INVALID_CREDENTIALS. The
            // asymmetry is intentional and contract-pinned: NO wire change —
            // narrowing A1 to the generic code would remove the recovery
            // signal, and widening A2 would confirm credential state on an
            // authenticated-session endpoint.
            if ("TEMPORARY_PASSWORD_EXPIRED".equals(guard.getCode())) {
                credentialAuditService.record("auth.first_login.expired", user.getId(), "DENIED",
                        guard.getCode(), user.getId(), user.getUsername());
            } else {
                credentialAuditService.record("auth.first_login.denied", user.getId(), "DENIED",
                        guard.getCode(), user.getId(), user.getUsername());
            }
            throw guard;
        }
        if (!passwordEncoder.matches(temporaryPassword, user.getPassword())) {
            credentialAuditService.record("auth.first_login.denied", user.getId(), "DENIED",
                    "INVALID_CREDENTIALS", user.getId(), user.getUsername());
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                    GENERIC_CREDENTIALS_MESSAGE);
        }

        CredentialLifecycleService.CredentialEvaluation evaluation =
                credentialLifecycleService.evaluate(user, now);
        String accessToken = jwtUtil.generateToken(user.getUsername(), accessTtlMs(), "access",
                accessClaims(user, evaluation));
        String refreshToken = refreshTokenService.createRefreshToken(user.getUsername()).getToken();
        credentialAuditService.record("auth.first_login.success", user.getId(), "SUCCESS",
                null, user.getId(), user.getUsername());
        return ResponseEntity.ok(new FirstLoginResponse(accessToken, refreshToken, true,
                SecurityState.CREDENTIAL_STATE_TEMPORARY));
    }

    /**
     * A2 — forced rotation replacing the temporary password with a
     * member-chosen one. Closes the rotation gate on success; a concurrent
     * loser fails closed with {@code 409 ROTATION_ALREADY_COMPLETED}.
     */
    @PostMapping("/change-password")
    public ResponseEntity<RotationResponse> changePassword(
            @RequestBody(required = false) FirstLoginChangePasswordRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest) {
        if (authentication == null || authentication.getName() == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Authentication required");
        }
        User user = userRepository.findByUsername(authentication.getName())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                        "UNAUTHENTICATED", "Authentication required"));

        Instant now = Instant.now();
        String source = sourceOf(httpRequest);
        try {
            rateLimitService.checkRotation(user.getUsername(), source);
        } catch (ApiException limited) {
            credentialAuditService.record("auth.rotation.rate_limited", user.getId(), "DENIED",
                    "RATE_LIMITED", user.getId(), user.getUsername());
            throw limited;
        }

        String current = request == null ? null : request.currentPassword();
        String next = request == null ? null : request.newPassword();
        String confirm = request == null ? null : request.confirmPassword();
        List<String> missing = new ArrayList<>();
        if (current == null || current.isBlank()) {
            missing.add("CURRENT_PASSWORD_REQUIRED");
        }
        if (next == null || next.isBlank()) {
            missing.add("NEW_PASSWORD_REQUIRED");
        }
        if (confirm == null || confirm.isBlank()) {
            missing.add("CONFIRM_PASSWORD_REQUIRED");
        }
        if (!missing.isEmpty()) {
            credentialAuditService.record("auth.rotation.validation_failed", user.getId(), "DENIED",
                    "VALIDATION_FAILED", user.getId(), user.getUsername());
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                    "The new password does not satisfy the password policy", policyDetails(missing));
        }

        try {
            temporaryCredentialService.assertRotationAllowed(user, now);
        } catch (ApiException guard) {
            auditRotationGuard(user, guard);
            throw guard;
        }
        if (!passwordEncoder.matches(current, user.getPassword())) {
            credentialAuditService.record("auth.rotation.denied", user.getId(), "DENIED",
                    "INVALID_CREDENTIALS", user.getId(), user.getUsername());
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                    GENERIC_CREDENTIALS_MESSAGE);
        }

        PasswordIdentity identity = new PasswordIdentity(user.getUsername(), user.getPhoneNumber(),
                user.getEmail(), user.getFullName());
        List<String> violations = passwordPolicyService.validate(next, confirm, current, identity);
        if (!violations.isEmpty()) {
            credentialAuditService.record("auth.rotation.validation_failed", user.getId(), "DENIED",
                    "VALIDATION_FAILED", user.getId(), user.getUsername());
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                    "The new password does not satisfy the password policy",
                    policyDetails(violations));
        }

        try {
            // T173 (019; Odin H1) — the presented current password travels to
            // the service so it is re-checked against the locked row; the
            // snapshot comparison above is a fast fail only, never the
            // authority for consuming the credential.
            credentialLifecycleService.rotate(user, current, next, user.getId(), user.getUsername());
        } catch (ApiException failed) {
            // Lifecycle-internal AUTH_-prefixed denials never reach the wire:
            // rotation endpoints disclose nothing beyond the contract codes.
            // This branch owns the single outcome audit row (FR-016/FR-017);
            // the service itself records no rotation-outcome rows.
            if ("AUTH_TEMPORARY_CREDENTIAL_EXPIRED".equals(failed.getCode())
                    || "AUTH_ACCOUNT_NOT_ELIGIBLE".equals(failed.getCode())) {
                credentialAuditService.record("auth.rotation.denied", user.getId(), "DENIED",
                        failed.getCode(), user.getId(), user.getUsername());
                throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                        GENERIC_CREDENTIALS_MESSAGE);
            }
            if ("INVALID_CREDENTIALS".equals(failed.getCode())) {
                // T173 (019; Odin H1) — locked-row current-password mismatch
                // (stale snapshot after a concurrent reprovision): one denial
                // row, no state change, generic wire shape.
                credentialAuditService.record("auth.rotation.denied", user.getId(), "DENIED",
                        failed.getCode(), user.getId(), user.getUsername());
            } else if ("ROTATION_ALREADY_COMPLETED".equals(failed.getCode())) {
                credentialAuditService.record("auth.rotation.conflict", user.getId(), "DENIED",
                        failed.getCode(), user.getId(), user.getUsername());
            } else if ("ROTATION_NOT_REQUIRED".equals(failed.getCode())) {
                credentialAuditService.record("auth.rotation.not_required", user.getId(), "DENIED",
                        failed.getCode(), user.getId(), user.getUsername());
            } else if ("VALIDATION_FAILED".equals(failed.getCode())) {
                credentialAuditService.record("auth.rotation.validation_failed", user.getId(), "DENIED",
                        failed.getCode(), user.getId(), user.getUsername());
            }
            throw failed;
        }

        credentialAuditService.record("auth.rotation.success", user.getId(), "SUCCESS",
                null, user.getId(), user.getUsername());
        CredentialLifecycleService.CredentialEvaluation evaluation =
                credentialLifecycleService.evaluate(user, now);
        return ResponseEntity.ok(new RotationResponse(
                evaluation.rotationRequired(),
                evaluation.credentialState().name()));
    }

    private void auditRotationGuard(User user, ApiException guard) {
        String action = switch (guard.getCode()) {
            case "ROTATION_ALREADY_COMPLETED" -> "auth.rotation.conflict";
            case "ROTATION_NOT_REQUIRED" -> "auth.rotation.not_required";
            default -> "auth.rotation.denied";
        };
        credentialAuditService.record(action, user.getId(), "DENIED",
                guard.getCode(), user.getId(), user.getUsername());
    }

    private long accessTtlMs() {
        return Duration.ofMinutes(Math.max(1, accessTtlMinutes)).toMillis();
    }

    /**
     * Limited-session access claims mirroring the sign-in claim contract so
     * the token authenticity filter accepts the session and the authoritative
     * gate keeps it rotation-gated until A2 succeeds.
     */
    private Map<String, Object> accessClaims(User user,
                                             CredentialLifecycleService.CredentialEvaluation evaluation) {
        UserDetails details = userLookupService.loadUserByUsername(user.getUsername());
        Map<String, Object> claims = new HashMap<>();
        claims.put("authorities", details.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority).collect(Collectors.toSet()));
        claims.put("is_mobile", false);
        claims.put("perm_epoch", user.getPermissionEpoch());
        claims.put("uid", user.getId());
        claims.put(SecurityState.CLAIM_MUST_CHANGE_PASSWORD, evaluation.rotationRequired());
        claims.put(SecurityState.CLAIM_ONBOARDING_REQUIRED, evaluation.onboardingRequired());
        claims.put(SecurityState.CLAIM_ONBOARDING_MISSING, evaluation.onboardingMissing());
        claims.put(SecurityState.CLAIM_CREDENTIAL_STATE, evaluation.credentialState().name());
        claims.put(SecurityState.CLAIM_CREDENTIAL_EPOCH, user.getCredentialStateVersion());
        claims.put(SecurityState.CLAIM_SECURITY_STATE_VERSION, SecurityState.SECURITY_STATE_VERSION);
        return claims;
    }

    /** Same canonical username rule as sign-in: phone normalization, exact match, then lower-case. */
    private User lookup(String presented) {
        String canonical = canonicalCandidate(presented);
        return userRepository.findByUsername(canonical)
                .or(() -> userRepository.findByUsername(canonical.toLowerCase(Locale.ROOT)))
                .orElse(null);
    }

    private String canonicalCandidate(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        try {
            String normalized = phoneNumberNormalizer.normalize(trimmed);
            if (normalized != null && !normalized.isBlank()) {
                return normalized;
            }
        } catch (IllegalArgumentException ignored) {
            // Non-phone username: fall through to the trimmed value.
        }
        return trimmed;
    }

    private String sourceOf(HttpServletRequest httpRequest) {
        if (httpRequest == null || httpRequest.getRemoteAddr() == null
                || httpRequest.getRemoteAddr().isBlank()) {
            return "unknown";
        }
        return httpRequest.getRemoteAddr();
    }

    private Map<String, Object> policyDetails(List<String> violations) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("violations", violations.stream()
                .map(code -> Map.of("code", code, "message", messageFor(code)))
                .toList());
        return details;
    }

    private String messageFor(String code) {
        return switch (code) {
            case "TOO_SHORT" -> "Use at least 12 characters";
            case "MISSING_UPPER" -> "Add an upper-case letter";
            case "MISSING_LOWER" -> "Add a lower-case letter";
            case "MISSING_NUMBER" -> "Add a number";
            case "MISSING_SYMBOL" -> "Add a symbol";
            case "COMMON_PASSWORD" -> "Choose a less common password";
            case "SAME_AS_CURRENT" -> "The new password must differ from the current one";
            case "CONTAINS_IDENTITY" -> "The password must not contain your identity details";
            case "MISMATCH" -> "The confirmation does not match";
            case "USERNAME_REQUIRED" -> "Username is required";
            case "TEMPORARY_PASSWORD_REQUIRED" -> "Temporary password is required";
            case "CURRENT_PASSWORD_REQUIRED" -> "Current password is required";
            case "NEW_PASSWORD_REQUIRED" -> "New password is required";
            case "CONFIRM_PASSWORD_REQUIRED" -> "Password confirmation is required";
            default -> "The password does not satisfy the policy";
        };
    }
}
