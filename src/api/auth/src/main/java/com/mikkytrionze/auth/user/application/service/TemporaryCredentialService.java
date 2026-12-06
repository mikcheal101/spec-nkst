package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.common.infrastructure.config.AuthPolicyConstants;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService.PasswordIdentity;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Issues write-once temporary credentials. The plaintext exists only in the returned record;
 * it is never stored on {@code User}, logged, or re-displayed after the single response.
 */
@Service
public class TemporaryCredentialService {

    private final PasswordPolicyService passwordPolicyService;
    private final PasswordEncoder passwordEncoder;
    private final int ttlDays;

    public TemporaryCredentialService(PasswordPolicyService passwordPolicyService,
                                      PasswordEncoder passwordEncoder,
                                      @Value("${auth.credentials.temporary-ttl-days:" + AuthPolicyConstants.DEFAULT_TEMPORARY_CREDENTIAL_TTL_DAYS + "}") int ttlDays) {
        this.passwordPolicyService = passwordPolicyService;
        this.passwordEncoder = passwordEncoder;
        this.ttlDays = ttlDays;
    }

    public TemporaryCredential issue(PasswordIdentity identity) {
        return issue(passwordPolicyService.generateTemporaryPassword(identity));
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
        return issue(plaintext);
    }

    private TemporaryCredential issue(String plaintext) {
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(ttlDays, ChronoUnit.DAYS);
        return new TemporaryCredential(plaintext, passwordEncoder.encode(plaintext), issuedAt, expiresAt);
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
