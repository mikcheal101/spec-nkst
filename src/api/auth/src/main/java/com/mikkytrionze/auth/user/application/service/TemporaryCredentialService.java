package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.user.application.service.PasswordPolicyService.PasswordIdentity;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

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
                                      @Value("${auth.credentials.temporary-ttl-days:30}") int ttlDays) {
        this.passwordPolicyService = passwordPolicyService;
        this.passwordEncoder = passwordEncoder;
        this.ttlDays = ttlDays;
    }

    public TemporaryCredential issue(PasswordIdentity identity) {
        String plaintext = passwordPolicyService.generateTemporaryPassword(identity);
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
