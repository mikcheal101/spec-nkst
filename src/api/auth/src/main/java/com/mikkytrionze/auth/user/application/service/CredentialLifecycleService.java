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

    @Transactional
    public void rotate(User user, String newPassword, Long actorId, String actorUsername) {
        assertCanAuthenticate(user, Instant.now());
        if (!user.isMustChangePassword()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "AUTH_SECURITY_STATE_REQUIRED",
                    "The account is not required to rotate its credential");
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        user.setTemporaryCredentialConsumedAt(Instant.now());
        user.setCredentialStateVersion(user.getCredentialStateVersion() + 1);
        userRepository.save(user);
        sessionCutoffService.cutoffUser(user, CredentialAuditService.CREDENTIAL_ROTATED, actorId, actorUsername);
        credentialAuditService.record(CredentialAuditService.CREDENTIAL_ROTATED, user.getId(),
                "SUCCESS", null, actorId, actorUsername);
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
