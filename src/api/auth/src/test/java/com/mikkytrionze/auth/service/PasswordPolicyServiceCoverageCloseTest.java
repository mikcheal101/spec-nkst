package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.user.application.service.PasswordPolicyService;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService.PasswordIdentity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;

/**
 * Coverage-close tests for {@link PasswordPolicyService#generateTemporaryPassword}:
 * the retry-after-rejection branch and the exhausted-attempts fail-closed branch.
 */
@ExtendWith(MockitoExtension.class)
class PasswordPolicyServiceCoverageCloseTest {

    private static final PasswordIdentity IDENTITY =
            new PasswordIdentity("member", null, null, null);

    @Test
    void generateTemporaryPassword_retriesOnceWhenCandidateRejected() {
        PasswordPolicyService service = spy(new PasswordPolicyService());
        doReturn(List.of("TOO_SHORT")).doReturn(List.of())
                .when(service).validate(anyString(), anyString(), isNull(), any());

        String password = service.generateTemporaryPassword(IDENTITY);

        assertTrue(new PasswordPolicyService().validate(password, password, null, IDENTITY)
                .isEmpty(), "retried candidate must satisfy the policy: " + password);
    }

    @Test
    void generateTemporaryPassword_failsClosedAfterExhaustedAttempts() {
        PasswordPolicyService service = spy(new PasswordPolicyService());
        doReturn(List.of("MISMATCH"))
                .when(service).validate(anyString(), anyString(), isNull(), any());

        assertThrows(IllegalStateException.class,
                () -> service.generateTemporaryPassword(IDENTITY));
    }
}
