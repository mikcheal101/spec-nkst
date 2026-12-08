package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import org.junit.jupiter.api.BeforeEach;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Coverage-close tests for {@link TemporaryCredentialService}: null-user, null-expiry,
 * null-instant, consumed and guard-ordering branches.
 */
@ExtendWith(MockitoExtension.class)
class TemporaryCredentialServiceCoverageCloseTest {

    @Mock PasswordPolicyService passwordPolicyService;
    @Mock PasswordEncoder passwordEncoder;

    private TemporaryCredentialService service;

    @BeforeEach
    void setUp() {
        service = new TemporaryCredentialService(passwordPolicyService, passwordEncoder, 7, 30);
    }

    private User rotationUser() {
        return User.builder().id(1L).username("member").password("hash")
                .accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(true)
                .temporaryPasswordExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS))
                .credentialStateVersion(1L)
                .build();
    }

    @Test
    void isExpired_withNullUser_isNeverExpired() {
        assertFalse(service.isExpired(null, Instant.now()));
    }

    @Test
    void isExpired_withRotationCleared_isNeverExpired() {
        User user = rotationUser();
        user.setMustChangePassword(false);
        user.setTemporaryPasswordExpiresAt(Instant.now().minus(1, ChronoUnit.DAYS));

        assertFalse(service.isExpired(user, Instant.now()));
    }

    @Test
    void isExpired_withUnsetExpiry_isNeverExpired() {
        User user = rotationUser();
        user.setTemporaryPasswordExpiresAt(null);

        assertFalse(service.isExpired(user, Instant.now()));
    }

    @Test
    void isExpired_withNullNow_defaultsToCurrentInstant() {
        User pending = rotationUser();
        User expired = rotationUser();
        expired.setTemporaryPasswordExpiresAt(Instant.now().minus(1, ChronoUnit.DAYS));

        assertFalse(service.isExpired(pending, null));
        assertTrue(service.isExpired(expired, null));
    }

    @Test
    void isConsumed_withNullUser_isNeverConsumed() {
        assertFalse(service.isConsumed(null));
    }

    @Test
    void isConsumed_withoutStamp_isNotConsumed() {
        assertFalse(service.isConsumed(rotationUser()));
    }

    @Test
    void isConsumed_withStamp_isConsumed() {
        User user = rotationUser();
        user.setTemporaryCredentialConsumedAt(Instant.now());

        assertTrue(service.isConsumed(user));
    }

    @Test
    void assertFirstLoginAllowed_withNullUser_deniesWithoutDisclosure() {
        ApiException error = assertThrows(ApiException.class,
                () -> service.assertFirstLoginAllowed(null, Instant.now()));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
        assertEquals("INVALID_CREDENTIALS", error.getCode());
    }

    @Test
    void assertFirstLoginAllowed_withRotationCleared_deniesWithoutDisclosure() {
        User user = rotationUser();
        user.setMustChangePassword(false);

        ApiException error = assertThrows(ApiException.class,
                () -> service.assertFirstLoginAllowed(user, Instant.now()));

        assertEquals("INVALID_CREDENTIALS", error.getCode());
    }

    @Test
    void assertFirstLoginAllowed_withConsumedCredential_deniesWithoutDisclosure() {
        User user = rotationUser();
        user.setTemporaryCredentialConsumedAt(Instant.now());

        ApiException error = assertThrows(ApiException.class,
                () -> service.assertFirstLoginAllowed(user, Instant.now()));

        assertEquals("INVALID_CREDENTIALS", error.getCode());
    }

    @Test
    void assertFirstLoginAllowed_withExpiredWindow_directsToReprovisioning() {
        User user = rotationUser();
        user.setTemporaryPasswordExpiresAt(Instant.now().minus(1, ChronoUnit.DAYS));

        ApiException error = assertThrows(ApiException.class,
                () -> service.assertFirstLoginAllowed(user, Instant.now()));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
        assertEquals("TEMPORARY_PASSWORD_EXPIRED", error.getCode());
    }

    @Test
    void assertFirstLoginAllowed_withPendingCredential_permits() {
        assertDoesNotThrow(
                () -> service.assertFirstLoginAllowed(rotationUser(), Instant.now()));
    }

    @Test
    void assertRotationAllowed_withNullUser_requiresAuthentication() {
        ApiException error = assertThrows(ApiException.class,
                () -> service.assertRotationAllowed(null, Instant.now()));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
        assertEquals("UNAUTHENTICATED", error.getCode());
    }

    @Test
    void assertRotationAllowed_withConsumedAfterCompletion_reportsConflict() {
        User user = rotationUser();
        user.setMustChangePassword(false);
        user.setTemporaryCredentialConsumedAt(Instant.now());

        ApiException error = assertThrows(ApiException.class,
                () -> service.assertRotationAllowed(user, Instant.now()));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("ROTATION_ALREADY_COMPLETED", error.getCode());
    }

    @Test
    void assertRotationAllowed_withClearedRotation_requiresStandardChange() {
        User user = rotationUser();
        user.setMustChangePassword(false);

        ApiException error = assertThrows(ApiException.class,
                () -> service.assertRotationAllowed(user, Instant.now()));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
        assertEquals("ROTATION_NOT_REQUIRED", error.getCode());
    }

    @Test
    void assertRotationAllowed_withConsumedPendingCredential_reportsConflict() {
        User user = rotationUser();
        user.setTemporaryCredentialConsumedAt(Instant.now());

        ApiException error = assertThrows(ApiException.class,
                () -> service.assertRotationAllowed(user, Instant.now()));

        assertEquals("ROTATION_ALREADY_COMPLETED", error.getCode());
    }

    @Test
    void assertRotationAllowed_withExpiredWindow_deniesWithoutDisclosure() {
        User user = rotationUser();
        user.setTemporaryPasswordExpiresAt(Instant.now().minus(1, ChronoUnit.DAYS));

        ApiException error = assertThrows(ApiException.class,
                () -> service.assertRotationAllowed(user, Instant.now()));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
        assertEquals("INVALID_CREDENTIALS", error.getCode());
    }

    @Test
    void assertRotationAllowed_withPendingCredential_permits() {
        assertDoesNotThrow(() -> service.assertRotationAllowed(rotationUser(), Instant.now()));
    }

    @Test
    void markConsumed_withNullNow_stampsCurrentInstant() {
        User user = rotationUser();

        service.markConsumed(user, null);

        assertNotNull(user.getTemporaryCredentialConsumedAt());
        assertTrue(service.isConsumed(user));
    }
}
