package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.user.application.service.PasswordPolicyService;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService.PasswordIdentity;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService.TemporaryCredential;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TemporaryCredentialServiceTest {

    private static final String HASHED = "$2a$10$7EqJtq98hPqEX7fNZaFWoO5u5r5Z5Q5X5Y5W5V5U5T5S5R5Q5P5O5N";
    private static final PasswordIdentity IDENTITY = new PasswordIdentity(
            "michael", "0240000001", "michael.owusu@example.com", "Michael Owusu");

    @Mock PasswordEncoder passwordEncoder;

    private PasswordPolicyService policy;
    private TemporaryCredentialService service;

    @BeforeEach
    void setUp() {
        policy = new PasswordPolicyService();
        service = new TemporaryCredentialService(policy, passwordEncoder, 30, 30);
        when(passwordEncoder.encode(anyString())).thenReturn(HASHED);
    }

    @Test
    void generatedCredentialsSatisfyThePolicy() {
        for (int i = 0; i < 50; i++) {
            TemporaryCredential credential = service.issue(IDENTITY);

            assertEquals(List.of(), policy.validate(credential.plaintext(), credential.plaintext(), null, IDENTITY));
            assertTrue(credential.plaintext().codePointCount(0, credential.plaintext().length()) >= 12);
        }
    }

    @Test
    void generatedCredentialsAreUniqueAcrossOneThousandIssuances() {
        Set<String> plaintexts = new HashSet<>();

        for (int i = 0; i < 1_000; i++) {
            plaintexts.add(service.issue(IDENTITY).plaintext());
        }

        assertEquals(1_000, plaintexts.size());
    }

    @Test
    void generatedCredentialsNeverContainIdentitySubstrings() {
        for (int i = 0; i < 100; i++) {
            String plaintext = service.issue(IDENTITY).plaintext().toLowerCase();

            assertFalse(plaintext.contains("michael"));
            assertFalse(plaintext.contains("0240000001"));
            assertFalse(plaintext.contains("owusu"));
            assertFalse(plaintext.contains("michael.owusu"));
        }
    }

    @Test
    void expiryIsExactlyThirtyDaysFromIssuance() {
        TemporaryCredential credential = service.issue(IDENTITY);

        assertEquals(credential.issuedAt().plus(30, ChronoUnit.DAYS), credential.expiresAt());
    }

    @Test
    void plaintextIsNeverExposedByToStringOrTheHashedValue() {
        TemporaryCredential credential = service.issue(IDENTITY);

        assertFalse(credential.toString().contains(credential.plaintext()));
        assertFalse(credential.toString().contains(HASHED));
        assertNotEquals(credential.plaintext(), credential.hashedPassword());
        assertEquals(HASHED, credential.hashedPassword());
    }
}
