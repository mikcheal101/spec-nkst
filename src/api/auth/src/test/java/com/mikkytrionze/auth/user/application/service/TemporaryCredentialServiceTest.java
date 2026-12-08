package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.user.application.service.PasswordPolicyService.PasswordIdentity;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TemporaryCredentialServiceTest {

    private final PasswordPolicyService passwordPolicyService = new PasswordPolicyService();
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final TemporaryCredentialService service =
            new TemporaryCredentialService(passwordPolicyService, passwordEncoder, 30, 30);

    private static final PasswordIdentity ROOT_IDENTITY =
            new PasswordIdentity("super-admin", null, null, null);

    @Test
    void issueFixed_acceptsAPolicyCompliantBootstrapPassword() {
        when(passwordEncoder.encode(anyString())).thenReturn("bcrypt-hash");

        TemporaryCredentialService.TemporaryCredential credential =
                service.issueFixed(ROOT_IDENTITY, "Operator!Bootstrap2026");

        assertEquals("Operator!Bootstrap2026", credential.plaintext());
        assertEquals("bcrypt-hash", credential.hashedPassword());
        assertTrue(credential.expiresAt().isAfter(credential.issuedAt()));
        verify(passwordEncoder).encode("Operator!Bootstrap2026");
    }

    @Test
    void issueFixed_rejectsAWeakPasswordWithoutEchoingIt() {
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> service.issueFixed(ROOT_IDENTITY, "weakvalue"));

        assertTrue(failure.getMessage().contains("TOO_SHORT"), failure.getMessage());
        assertFalse(failure.getMessage().contains("weakvalue"),
                "the rejected plaintext must never be written into the failure message");
        verify(passwordEncoder, never()).encode(anyString());
    }

    @Test
    void issueFixed_rejectsAPasswordContainingTheUsername() {
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> service.issueFixed(ROOT_IDENTITY, "Super-admin!2026Aa"));

        assertTrue(failure.getMessage().contains("CONTAINS_IDENTITY"), failure.getMessage());
        verify(passwordEncoder, never()).encode(anyString());
    }
}
