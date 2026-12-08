package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T189 (019; Odin L2) — expired-password oracle parity pin. The A1/A2
 * asymmetry is intentional and contract-pinned, so this test pins the wire
 * shapes against accidental change: A1 surfaces expiry distinctly as
 * {@code 401 TEMPORARY_PASSWORD_EXPIRED} (reprovisioning-recovery signal,
 * auth-contract &sect;3.4) while A2 collapses the same state into generic
 * {@code 401 INVALID_CREDENTIALS} (auth-contract &sect;4.4). NO wire change —
 * any change here must go through the contract first.
 */
@ExtendWith(MockitoExtension.class)
class ExpiredPasswordParityTest {

    @Mock
    PasswordEncoder passwordEncoder;

    private TemporaryCredentialService service() {
        return new TemporaryCredentialService(new PasswordPolicyService(), passwordEncoder, 7, 30);
    }

    private User expiredMember() {
        return User.builder().id(1L).username("member").password("temp-hash")
                .accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(true)
                .temporaryPasswordExpiresAt(Instant.now().minus(1, ChronoUnit.DAYS))
                .build();
    }

    @Test
    void a1_expiredTemporaryPassword_surfacesDistinct401ForReprovisioningRecovery() {
        ApiException error = assertThrows(ApiException.class,
                () -> service().assertFirstLoginAllowed(expiredMember(), Instant.now()));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
        assertEquals("TEMPORARY_PASSWORD_EXPIRED", error.getCode());
        assertTrue(error.getMessage().toLowerCase().contains("provision"),
                "A1 must keep directing holders to admin reprovisioning, was: " + error.getMessage());
    }

    @Test
    void a2_expiredTemporaryPassword_collapsesToGeneric401InvalidCredentials() {
        ApiException error = assertThrows(ApiException.class,
                () -> service().assertRotationAllowed(expiredMember(), Instant.now()));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
        assertEquals("INVALID_CREDENTIALS", error.getCode());
        assertEquals("Invalid credentials", error.getMessage());
    }

    @Test
    void parity_sameExpiredCredential_divergesOnlyByOperation() {
        TemporaryCredentialService service = service();

        ApiException firstLogin = assertThrows(ApiException.class,
                () -> service.assertFirstLoginAllowed(expiredMember(), Instant.now()));
        ApiException rotation = assertThrows(ApiException.class,
                () -> service.assertRotationAllowed(expiredMember(), Instant.now()));

        assertNotEquals(firstLogin.getCode(), rotation.getCode(),
                "the A1/A2 asymmetry itself is the pinned contract");
        assertEquals(firstLogin.getStatus(), rotation.getStatus(),
                "both operations deny with the same 401 status");
    }

    @Test
    void unexpiredRotationPendingCredential_passesBothGuards() {
        User user = User.builder().id(2L).username("member").password("temp-hash")
                .accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(true)
                .temporaryPasswordExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS))
                .build();
        TemporaryCredentialService service = service();

        // Neither guard throws for a live rotation-pending credential: the
        // isExpired-false sides of both A1 and A2 guards.
        assertDoesNotThrow(() -> service.assertFirstLoginAllowed(user, Instant.now()));
        assertDoesNotThrow(() -> service.assertRotationAllowed(user, Instant.now()));
    }
}
