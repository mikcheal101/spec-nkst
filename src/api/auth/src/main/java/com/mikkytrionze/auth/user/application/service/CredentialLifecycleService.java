package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.infrastructure.observability.CredentialMetrics;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService.PasswordIdentity;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService.TemporaryCredential;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Single credential/onboarding state machine. Every transition is fail-closed: an unknown or
 * inconsistent state never resolves to administrative access.
 */
@Service
@RequiredArgsConstructor
public class CredentialLifecycleService {

    public enum CredentialState {
        TEMPORARY, ACTIVE, EXPIRED
    }

    public record CredentialEvaluation(
            CredentialState credentialState,
            boolean rotationRequired,
            boolean expired,
            boolean profileIncomplete,
            boolean onboardingRequired,
            List<String> onboardingMissing
    ) {
    }

    private final TemporaryCredentialService temporaryCredentialService;
    private final SessionCutoffService sessionCutoffService;
    private final CredentialAuditService credentialAuditService;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final CredentialMetrics credentialMetrics;
    private final PasswordPolicyService passwordPolicyService;

    @Transactional
    public TemporaryCredential issue(User user, Long actorId, String actorUsername, String source) {
        long start = System.nanoTime();
        try {
            TemporaryCredential credential = temporaryCredentialService.issue(identityOf(user));
            applyTemporaryCredential(user, credential, actorId);
            userRepository.save(user);
            credentialAuditService.record(CredentialAuditService.CREDENTIAL_ISSUED, user.getId(),
                    "SUCCESS", source, actorId, actorUsername);
            return credential;
        } catch (RuntimeException ex) {
            credentialMetrics.provisioningFailure("ISSUE");
            throw ex;
        } finally {
            credentialMetrics.provisioningLatency(java.time.Duration.ofNanos(System.nanoTime() - start));
        }
    }

    /**
     * T029 (019 US1; research R-02; FR-006) — single-winner forced rotation.
     *
     * <p>Exactly one {@code auth.rotation.*} outcome row is written per rotation
     * attempt, and it is written by the calling endpoint
   * ({@code FirstLoginController}, {@code auth.rotation.*} per auth-contract
   * &sect;4.6; FR-016/FR-017). This service emits no rotation-outcome audit
   * rows so the two layers can never double-record. A successful rotation
   * additionally emits exactly one {@code AUTH_SESSION_CUTOFF}
   * session-revocation row via {@code SessionCutoffService} (2 rows total on
   * success: 1 outcome + 1 revocation; the revocation row is expected security
   * evidence and must never be suppressed).
   *
   * <p>T173 (019; Odin H1) — the presented current password is re-checked
   * against the locked row after the reload, never trusted from the caller
   * snapshot alone. A concurrent reprovision/reset between the endpoint's
   * snapshot read and this reload replaces the hash while the gate stays
   * armed; trusting the snapshot comparison alone would let the holder of
   * the superseded credential consume the fresh one. The locked-row
   * comparison fails such attempts closed with
   * {@code 401 INVALID_CREDENTIALS} and mutates nothing.
   *
   * <p>Validate-before-mutate: the caller snapshot is checked with
     * {@link #assertCanAuthenticate} plus
     * {@link TemporaryCredentialService#assertRotationAllowed} before any state
     * changes. The authoritative row is then re-read under a write lock so
     * concurrent rotations serialize; the loser observes the winner's
     * {@code temporary_credential_consumed_at} stamp and fails closed with
     * {@code 409 ROTATION_ALREADY_COMPLETED} plus a denial audit, mutating
     * nothing. Composition (FR-007) and temporary-reuse rejection (FR-008) are
     * enforced before encoding. Exactly one winner consumes the temporary
     * credential, clears the gate, bumps the credential epoch, cuts off other
     * sessions, and records success.
     */
    @Transactional
    public void rotate(User user, String currentPassword, String newPassword,
                       Long actorId, String actorUsername) {
        Instant now = Instant.now();
        try {
            assertCanAuthenticate(user, now);
            temporaryCredentialService.assertRotationAllowed(user, now);
        } catch (ApiException denied) {
            throw denied;
        }

        User managed = reloadForRotation(user, actorId, actorUsername);
        try {
            assertCanAuthenticate(managed, now);
            temporaryCredentialService.assertRotationAllowed(managed, now);
        } catch (ApiException denied) {
            throw denied;
        }

        // T173 (019; Odin H1) — authoritative current-password check on the
        // locked row. The endpoint already compared against its snapshot, but
        // a concurrent reprovision may have replaced the hash since that
        // read; only the locked-row comparison may authorize consumption.
        if (!passwordEncoder.matches(currentPassword, managed.getPassword())) {
            // No audit row here: the caller records the single
            // auth.rotation.denied outcome row (FR-016/FR-017).
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                    "Invalid credentials");
        }

        List<String> violations = new ArrayList<>(passwordPolicyService.validate(
                newPassword, newPassword, null, identityOf(managed)));
        if (newPassword != null && managed.getPassword() != null
                && passwordEncoder.matches(newPassword, managed.getPassword())) {
            violations.add("SAME_AS_CURRENT");
        }
        if (!violations.isEmpty()) {
            // No audit row here: the caller records the single
            // auth.rotation.validation_failed outcome row (FR-016/FR-017).
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                    "The new password does not satisfy the password policy",
                    policyDetails(violations));
        }

        managed.setPassword(passwordEncoder.encode(newPassword));
        temporaryCredentialService.markConsumed(managed, now);
        managed.setMustChangePassword(false);
        managed.setCredentialStateVersion(managed.getCredentialStateVersion() + 1);
        userRepository.save(managed);
        sessionCutoffService.cutoffUser(managed, CredentialAuditService.CREDENTIAL_ROTATED, actorId, actorUsername);
        // No success outcome row here either: the caller records the single
        // auth.rotation.success outcome row (FR-016/FR-017; T100). The
        // AUTH_SESSION_CUTOFF row above is the second, expected
        // session-revocation row on success (2 rows total), not a
        // rotation-outcome row — it must never be suppressed.

        // The caller-supplied instance is detached: reflect the committed outcome so
        // endpoints re-evaluating the gate from it observe the cleared rotation state.
        user.setPassword(managed.getPassword());
        user.setMustChangePassword(false);
        user.setTemporaryCredentialConsumedAt(managed.getTemporaryCredentialConsumedAt());
        user.setCredentialStateVersion(managed.getCredentialStateVersion());
    }

    /**
     * Self-service or administrative password change. The policy is enforced here, before any
     * encoding, so no caller-supplied password can bypass the composition/identity rules.
     */
    @Transactional
    public void changePassword(User user, String currentPassword, String newPassword,
                               Long actorId, String actorUsername, String source) {
        List<String> violations = passwordPolicyService.validate(
                newPassword, newPassword, currentPassword, identityOf(user));
        if (!violations.isEmpty()) {
            credentialAuditService.record(CredentialAuditService.CREDENTIAL_ROTATION_DENIED,
                    user.getId(), "DENIED", "PASSWORD_POLICY_VIOLATION", actorId, actorUsername);
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_POLICY_VIOLATION",
                    "The new password does not satisfy the password policy",
                    policyDetails(violations));
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        sessionCutoffService.cutoffUser(user, "PASSWORD_CHANGED", actorId, actorUsername);
        credentialAuditService.record(CredentialAuditService.CREDENTIAL_ROTATED, user.getId(),
                "SUCCESS", source, actorId, actorUsername);
    }

    private Map<String, Object> policyDetails(List<String> violations) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("violations", violations.stream()
                .map(code -> Map.of("code", code))
                .toList());
        return details;
    }

    /**
     * Re-reads the authoritative rotation row under a write lock so concurrent
     * rotations serialize inside the transaction. A missing row fails closed as
     * an ineligible account. No audit row here: the caller owns the single
     * per-outcome row (FR-016/FR-017).
     */
    private User reloadForRotation(User user, Long actorId, String actorUsername) {
        if (user == null || user.getId() == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_ACCOUNT_NOT_ELIGIBLE",
                    "Account is not eligible to authenticate");
        }
        Optional<User> managed = userRepository.findByIdForUpdate(user.getId());
        if (managed.isEmpty()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_ACCOUNT_NOT_ELIGIBLE",
                    "Account is not eligible to authenticate");
        }
        return managed.get();
    }

    @Transactional
    public TemporaryCredential reset(User user, Long actorId, String actorUsername, String source) {
        long start = System.nanoTime();
        try {
            TemporaryCredential credential = temporaryCredentialService.issue(identityOf(user));
            applyTemporaryCredential(user, credential, actorId);
            userRepository.save(user);
            sessionCutoffService.cutoffUser(user, CredentialAuditService.CREDENTIAL_RESET, actorId, actorUsername);
            credentialAuditService.record(CredentialAuditService.CREDENTIAL_RESET, user.getId(),
                    "SUCCESS", source, actorId, actorUsername);
            return credential;
        } catch (RuntimeException ex) {
            credentialMetrics.provisioningFailure("RESET");
            throw ex;
        } finally {
            credentialMetrics.provisioningLatency(java.time.Duration.ofNanos(System.nanoTime() - start));
        }
    }

    public CredentialEvaluation evaluate(User user, Instant now) {
        boolean rotationRequired = user.isMustChangePassword();
        boolean expired = rotationRequired
                && user.getTemporaryPasswordExpiresAt() != null
                && user.getTemporaryPasswordExpiresAt().isBefore(now);
        boolean profileIncomplete = user.isProfileRequired()
                && (isBlank(user.getFullName()) || isBlank(user.getEmail()) || isBlank(user.getPhoneNumber()));

        CredentialState state = expired
                ? CredentialState.EXPIRED
                : rotationRequired ? CredentialState.TEMPORARY : CredentialState.ACTIVE;

        List<String> missing = new ArrayList<>();
        if (rotationRequired) {
            missing.add("PASSWORD");
        }
        if (profileIncomplete) {
            missing.add("PROFILE");
        }
        return new CredentialEvaluation(state, rotationRequired, expired, profileIncomplete,
                rotationRequired || profileIncomplete, List.copyOf(missing));
    }

    public void assertCanAuthenticate(User user, Instant now) {
        if (user == null || user.getAccountStatus() != AccountStatus.ACTIVE) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_ACCOUNT_NOT_ELIGIBLE",
                    "Account is not eligible to authenticate");
        }
        CredentialEvaluation evaluation = evaluate(user, now);
        if (evaluation.expired()) {
            credentialMetrics.expiredCredentialDenied();
            throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_TEMPORARY_CREDENTIAL_EXPIRED",
                    "The temporary credential has expired");
        }
    }

    private void applyTemporaryCredential(User user, TemporaryCredential credential, Long actorId) {
        user.setPassword(credential.hashedPassword());
        user.setMustChangePassword(true);
        user.setPasswordIssuedAt(credential.issuedAt());
        user.setTemporaryPasswordExpiresAt(credential.expiresAt());
        user.setPasswordIssuedBy(actorId);
        user.setTemporaryCredentialConsumedAt(null);
        user.setCredentialStateVersion(user.getCredentialStateVersion() + 1);
    }

    private PasswordIdentity identityOf(User user) {
        return new PasswordIdentity(user.getUsername(), user.getPhoneNumber(), user.getEmail(),
                user.getFullName());
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
