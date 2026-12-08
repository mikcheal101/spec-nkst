package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.infrastructure.config.AuthPolicyConstants;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService.PasswordIdentity;
import com.mikkytrionze.auth.user.domain.model.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Issues write-once temporary credentials. The plaintext exists only in the returned record;
 * it is never stored on {@code User}, logged, or re-displayed after the single response.
 *
 * <p>T028 (019 US1; research R-02; FR-001, FR-009) — A1/A2 lifecycle rules. The clock starts
 * at issuance ({@code password_issued_at}); failed attempts, refreshes, and token renewals
 * never extend the window. A credential is single-use: once rotation succeeds it is consumed
 * and never authenticates again. Recovery is reprovisioning-only: an expired or consumed
 * credential is unusable, and only an authorized admin reprovisioning/reset may issue a fresh
 * credential with a new 7-day window (see {@link #reissue(PasswordIdentity)}).
 *
 * <p>Public API stability note for T029/T030: the guard methods below are additive-only.
 * T029 (single-winner rotation) calls {@link #assertRotationAllowed(User, Instant)} before
 * mutating and {@link #markConsumed(User, Instant)} to invalidate. T030 (A1/A2 endpoints)
 * calls {@link #assertFirstLoginAllowed(User, Instant)} and
 * {@link #assertRotationAllowed(User, Instant)} and maps the thrown {@code ApiException}
 * codes to the {@code contracts/auth-contract.md} sections 3–4 wire responses. Existing
 * methods ({@link #issue(PasswordIdentity)}, {@link #issueFixed(PasswordIdentity, String)})
 * are unchanged.
 */
@Service
public class TemporaryCredentialService {

    private final PasswordPolicyService passwordPolicyService;
    private final PasswordEncoder passwordEncoder;
    private final int memberTtlDays;
    private final int governanceTtlDays;

    public TemporaryCredentialService(PasswordPolicyService passwordPolicyService,
                                      PasswordEncoder passwordEncoder,
                                      @Value("${auth.credentials.member-ttl-days:${auth.credentials.temporary-ttl-days:" + AuthPolicyConstants.DEFAULT_MEMBER_TEMPORARY_CREDENTIAL_TTL_DAYS + "}}") int memberTtlDays,
                                      @Value("${auth.credentials.governance-ttl-days:" + AuthPolicyConstants.DEFAULT_GOVERNANCE_TEMPORARY_CREDENTIAL_TTL_DAYS + "}") int governanceTtlDays) {
        this.passwordPolicyService = passwordPolicyService;
        this.passwordEncoder = passwordEncoder;
        this.memberTtlDays = memberTtlDays;
        this.governanceTtlDays = governanceTtlDays;
    }

    public TemporaryCredential issue(PasswordIdentity identity) {
        return issue(passwordPolicyService.generateTemporaryPassword(identity), memberTtlDays);
    }

    /**
     * T179 (019; Odin M2) — governance-credential issuance. Admin/governance
     * accounts reprovision with the 30-day governance window
     * ({@code auth.credentials.governance-ttl-days}), never the 7-day member
     * window. Single-reveal semantics match {@link #issue(PasswordIdentity)}.
     *
     * @param identity identity the generated credential must avoid echoing
     * @return fresh single-reveal credential opening a governance TTL window
     */
    public TemporaryCredential issueGovernance(PasswordIdentity identity) {
        return issue(passwordPolicyService.generateTemporaryPassword(identity), governanceTtlDays);
    }

    /**
     * Issues a credential from an operator-supplied plaintext, used for the initial root
     * super-admin bootstrap on a fresh install. Unlike a generated credential the plaintext is
     * already known to the operator, so it is never written to the seed-output file. It still
     * passes the same composition policy and remains a write-once temporary credential.
     */
    public TemporaryCredential issueFixed(PasswordIdentity identity, String plaintext) {
        List<String> violations = passwordPolicyService.validate(plaintext, plaintext, null, identity);
        if (!violations.isEmpty()) {
            // Report the rule codes only; never echo the candidate password into logs.
            throw new IllegalStateException(
                    "Operator-supplied bootstrap credential does not satisfy the password policy: " + violations);
        }
        // T179: the root bootstrap credential keeps the member window (behavior
        // unchanged); governance issuance is opt-in via issueGovernance.
        return issue(plaintext, memberTtlDays);
    }

    private TemporaryCredential issue(String plaintext, int ttlDays) {
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(ttlDays, ChronoUnit.DAYS);
        return new TemporaryCredential(plaintext, passwordEncoder.encode(plaintext), issuedAt, expiresAt);
    }

    /**
     * Returns the configured member temporary-credential lifetime in days (7
     * for 019 member onboarding per {@code auth.credentials.member-ttl-days},
     * falling back to the legacy {@code auth.credentials.temporary-ttl-days}).
     * Both issuance and reprovisioning of member credentials derive expiry
     * from this value.
     *
     * @return TTL days applied to every member credential issued by this service
     */
    public int getTtlDays() {
        return memberTtlDays;
    }

    /**
     * T179 (019; Odin M2) — returns the configured admin/governance
     * temporary-credential lifetime in days (30 per
     * {@code auth.credentials.governance-ttl-days}).
     *
     * @return TTL days applied to every governance credential issued by this service
     */
    public int getGovernanceTtlDays() {
        return governanceTtlDays;
    }

    /**
     * Reprovisioning-only recovery primitive (R-02; FR-001, FR-009). Issues a fresh
     * temporary credential with a new full TTL window for an expired, consumed, or lost
     * credential. The previous credential is NOT usable after this: callers must persist
     * the new hash and clear {@code temporary_credential_consumed_at} via the
     * authenticated reset path.
     *
     * <p>Validate-before-mutate contract: the caller MUST enforce admin-only authorization
     * (see {@code UserGovernanceService.resetCredential}, T026) before invoking this
     * method — self-service recovery is rejected by R-02. The caller MUST also bump
     * {@code credential_state_version} and write a {@code CREDENTIAL_RESET} audit event
     * (see {@code CredentialLifecycleService.reset}). This method performs issuance only
     * and mutates nothing, so the guard ordering stays with the caller.
     *
     * @param identity identity the generated credential must avoid echoing
     * @return fresh single-reveal credential opening a new TTL window
     */
    public TemporaryCredential reissue(PasswordIdentity identity) {
        return issue(identity);
    }

    /**
     * Pure 7-day expiry predicate. Reads the authoritative
     * {@code temporary_password_expires_at} timestamp only; failed attempts, refreshes,
     * and renewals never extend the window because this check performs no mutation.
     * Fail-closed: an account that is not rotation-pending is never "expired" — it is
     * handled by the rotation-required guards instead.
     *
     * @param user account under evaluation; {@code null} is never expired
     * @param now  evaluation instant; {@code null} defaults to {@code Instant.now()}
     * @return {@code true} only when rotation is pending and the window has passed
     */
    public boolean isExpired(User user, Instant now) {
        if (user == null || !user.isMustChangePassword()) {
            return false;
        }
        Instant expiresAt = user.getTemporaryPasswordExpiresAt();
        if (expiresAt == null) {
            return false;
        }
        Instant effectiveNow = now == null ? Instant.now() : now;
        return expiresAt.isBefore(effectiveNow);
    }

    /**
     * Single-use predicate (FR-009). A credential is consumed once rotation records
     * {@code temporary_credential_consumed_at}; a consumed credential never
     * authenticates again, even within its original 7-day window.
     *
     * @param user account under evaluation; {@code null} is never consumed
     * @return {@code true} when rotation already invalidated the temporary credential
     */
    public boolean isConsumed(User user) {
        return user != null && user.getTemporaryCredentialConsumedAt() != null;
    }

    /**
     * A1 first-login guard (auth-contract.md section 3.4). Validates, in order, without
     * mutating: unknown or already-rotated accounts fail with generic
     * {@code 401 INVALID_CREDENTIALS} (no account-existence signal, FR-015); an expired
     * window fails with {@code 401 TEMPORARY_PASSWORD_EXPIRED} directing the holder to
     * request admin re-provisioning (R-02 recovery path).
     *
     * @param user account resolved for the presented username
     * @param now  evaluation instant; {@code null} defaults to {@code Instant.now()}
     * @throws ApiException {@code 401 INVALID_CREDENTIALS} or
     *                      {@code 401 TEMPORARY_PASSWORD_EXPIRED}
     */
    public void assertFirstLoginAllowed(User user, Instant now) {
        if (user == null || !user.isMustChangePassword() || isConsumed(user)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                    "Invalid credentials");
        }
        if (isExpired(user, now)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "TEMPORARY_PASSWORD_EXPIRED",
                    "The temporary password has expired. Ask an administrator to provision a new credential.");
        }
    }

    /**
     * A2 forced-rotation guard (auth-contract.md section 4.4). Validates, in order,
     * without mutating: a missing session fails {@code 401 UNAUTHENTICATED}; an already
     * completed rotation fails closed with {@code 409 ROTATION_ALREADY_COMPLETED} when a
     * consumed credential proves a concurrent rotation won, otherwise {@code 403
     * ROTATION_NOT_REQUIRED} directing the caller to the standard password-change path;
     * an expired window fails with generic {@code 401 INVALID_CREDENTIALS} (per the A2
     * contract row, expired current passwords disclose nothing beyond the generic code).
     *
     * @param user rotation-pending account resolved from the limited session
     * @param now  evaluation instant; {@code null} defaults to {@code Instant.now()}
     * @throws ApiException {@code 401 UNAUTHENTICATED}, {@code 401 INVALID_CREDENTIALS},
     *                      {@code 403 ROTATION_NOT_REQUIRED}, or
     *                      {@code 409 ROTATION_ALREADY_COMPLETED}
     */
    public void assertRotationAllowed(User user, Instant now) {
        if (user == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED",
                    "Authentication required");
        }
        if (!user.isMustChangePassword()) {
            if (isConsumed(user)) {
                throw new ApiException(HttpStatus.CONFLICT, "ROTATION_ALREADY_COMPLETED",
                        "Rotation already completed. Sign in with the new password.");
            }
            throw new ApiException(HttpStatus.FORBIDDEN, "ROTATION_NOT_REQUIRED",
                    "The account is not required to rotate its credential");
        }
        if (isConsumed(user)) {
            throw new ApiException(HttpStatus.CONFLICT, "ROTATION_ALREADY_COMPLETED",
                    "Rotation already completed. Sign in with the new password.");
        }
        if (isExpired(user, now)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                    "Invalid credentials");
        }
    }

    /**
     * Single-use invalidation primitive for T029 (FR-009). Validate-before-mutate: the
     * account must still be rotation-pending, unconsumed, and unexpired, otherwise this
     * throws the same lifecycle denial {@link #assertRotationAllowed(User, Instant)}
     * reports and mutates nothing. On success it stamps
     * {@code temporary_credential_consumed_at}, after which {@link #isConsumed(User)}
     * holds and the temporary credential never authenticates again.
     *
     * @param user rotation-pending account that just completed rotation
     * @param now  consumption instant; {@code null} defaults to {@code Instant.now()}
     * @throws ApiException when the credential is not in a consumable state
     */
    public void markConsumed(User user, Instant now) {
        assertRotationAllowed(user, now);
        user.setTemporaryCredentialConsumedAt(now == null ? Instant.now() : now);
    }

    public record TemporaryCredential(
            String plaintext,
            String hashedPassword,
            Instant issuedAt,
            Instant expiresAt
    ) {
        @Override
        public String toString() {
            return "TemporaryCredential[issuedAt=" + issuedAt + ", expiresAt=" + expiresAt + "]";
        }
    }
}
