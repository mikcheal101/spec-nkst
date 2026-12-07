package com.mikkytrionze.auth.controller;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.application.service.AuditLogService;
import com.mikkytrionze.auth.common.application.service.RateLimitService;
import com.mikkytrionze.auth.common.application.service.StepUpGuardService;
import com.mikkytrionze.auth.common.infrastructure.config.RateLimitConfig;
import com.mikkytrionze.auth.common.infrastructure.observability.CredentialMetrics;
import com.mikkytrionze.auth.user.api.ProfileSecurityController;
import com.mikkytrionze.auth.user.api.request.ChangePasswordRequest;
import com.mikkytrionze.auth.user.application.service.CredentialAuditService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService;
import com.mikkytrionze.auth.user.application.service.SessionCutoffService;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * C1/T139. Every password-setting path goes through {@link PasswordPolicyService}; a common,
 * identity-derived, or sub-12-character password is rejected with its specific code and writes
 * no state. This replaces the pre-hardening direct-encode behaviour.
 */
@ExtendWith(MockitoExtension.class)
class ProfileSecurityControllerTest {

    private static final String USERNAME = "0240000001";
    private static final String CURRENT = "Old!Passw0rd123";

    @Mock UserRepository userRepository;
    @Mock AuditLogService auditLogService;
    @Mock RateLimitService rateLimitService;
    @Mock RateLimitConfig rateLimitConfig;
    @Mock StepUpGuardService stepUpGuardService;
    @Mock SessionCutoffService sessionCutoffService;
    @Mock TemporaryCredentialService temporaryCredentialService;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private ProfileSecurityController controller;
    private User user;
    private String originalHash;

    @BeforeEach
    void setUp() {
        CredentialLifecycleService lifecycle = new CredentialLifecycleService(
                temporaryCredentialService, sessionCutoffService,
                new CredentialAuditService(auditLogService), userRepository, passwordEncoder,
                new CredentialMetrics(new SimpleMeterRegistry()), new PasswordPolicyService());
        controller = new ProfileSecurityController(userRepository, passwordEncoder, lifecycle,
                auditLogService, rateLimitService, rateLimitConfig, stepUpGuardService);

        originalHash = passwordEncoder.encode(CURRENT);
        user = User.builder()
                .id(7L)
                .username(USERNAME)
                .phoneNumber(USERNAME)
                .email("member@example.test")
                .fullName("Member Seven")
                .password(originalHash)
                .accountStatus(AccountStatus.ACTIVE)
                .build();
        lenient().when(userRepository.findByUsername(USERNAME)).thenReturn(Optional.of(user));
        lenient().when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(rateLimitConfig.getStepupGovernanceMaxRequests()).thenReturn(5);
        lenient().when(rateLimitConfig.getStepupGovernanceWindowMinutes()).thenReturn(15);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(USERNAME, null, List.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void change(String newPassword) {
        ChangePasswordRequest request = new ChangePasswordRequest();
        request.setCurrentPassword(CURRENT);
        request.setNewPassword(newPassword);
        request.setStepUpToken("valid-step-up");
        controller.changePassword(request,
                SecurityContextHolder.getContext().getAuthentication(),
                new MockHttpServletRequest("POST", "/api/v1/profile/change-password"));
    }

    private void assertRejected(String newPassword, String expectedCode) {
        ApiException ex = assertThrows(ApiException.class, () -> change(newPassword));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("PASSWORD_POLICY_VIOLATION", ex.getCode());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> violations = (List<Map<String, Object>>) ex.getDetails().get("violations");
        assertTrue(violations.stream().anyMatch(v -> expectedCode.equals(v.get("code"))),
                () -> "expected " + expectedCode + " in " + violations);
        assertEquals(originalHash, user.getPassword(), "rejected input must not change the password");
        verify(userRepository, never()).save(any(User.class));
        verifyNoInteractions(sessionCutoffService);
    }

    @Test
    void rejectsAPasswordShorterThanTwelveCharacters() {
        assertRejected("Ab!1short", "TOO_SHORT");
    }

    @Test
    void rejectsACommonPassword() {
        assertRejected("password123456", "COMMON_PASSWORD");
    }

    @Test
    void rejectsAPasswordContainingTheUsername() {
        assertRejected("Aa1!" + USERNAME + "xy", "CONTAINS_IDENTITY");
    }

    @Test
    void rejectsAPasswordContainingTheEmailLocalPart() {
        assertRejected("Aa1!memberxy", "CONTAINS_IDENTITY");
    }

    @Test
    void acceptsAPolicyCompliantPasswordAndCutsOffSessions() {
        ChangePasswordRequest request = new ChangePasswordRequest();
        request.setCurrentPassword(CURRENT);
        request.setNewPassword("Rotated!Passw0rd123");
        request.setStepUpToken("valid-step-up");

        controller.changePassword(request,
                SecurityContextHolder.getContext().getAuthentication(),
                new MockHttpServletRequest("POST", "/api/v1/profile/change-password"));

        verify(stepUpGuardService).requireValidStepUp("valid-step-up", 7L);
        verify(userRepository).save(user);
        verify(sessionCutoffService).cutoffUser(user, "PASSWORD_CHANGED", 7L, USERNAME);
        assertTrue(passwordEncoder.matches("Rotated!Passw0rd123", user.getPassword()));
    }

    @Test
    void rejectsAnIncorrectCurrentPasswordBeforeAnyPolicyOrWrite() {
        ChangePasswordRequest request = new ChangePasswordRequest();
        request.setCurrentPassword("Wrong!Passw0rd123");
        request.setNewPassword("Rotated!Passw0rd123");
        request.setStepUpToken("valid-step-up");

        ApiException ex = assertThrows(ApiException.class, () -> controller.changePassword(request,
                SecurityContextHolder.getContext().getAuthentication(),
                new MockHttpServletRequest("POST", "/api/v1/profile/change-password")));

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        assertEquals("INVALID_CREDENTIALS", ex.getCode());
        assertEquals(originalHash, user.getPassword());
        verify(userRepository, never()).save(any(User.class));
        verifyNoInteractions(stepUpGuardService, sessionCutoffService);
        verify(rateLimitService).check(anyString(), anyInt(), anyInt());
    }
}
