package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.application.exception.ApiErrorResponse;
import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.application.exception.GlobalExceptionHandler;
import com.mikkytrionze.auth.user.api.request.OnboardingProfileRequest;
import com.mikkytrionze.auth.user.application.service.CredentialAuditService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialEvaluation;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialState;
import com.mikkytrionze.auth.user.application.service.OnboardingService;
import com.mikkytrionze.auth.user.application.service.PhoneNumberNormalizer;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * T190 (019; Odin L3) — concurrent profile duplicates fail closed as 409.
 * The exists-check-then-save sequence races with a concurrent commit: when the
 * loser hits the unique violation at flush time, the service re-probes and
 * returns the same attributed 409 shape (code plus
 * {@code details.conflictingField}) as the pre-check path — never a 500.
 */
@ExtendWith(MockitoExtension.class)
class OnboardingConcurrentDuplicateTest {

    @Mock private UserRepository userRepository;
    @Mock private CredentialLifecycleService credentialLifecycleService;
    @Mock private CredentialAuditService credentialAuditService;

    private OnboardingService service;

    @BeforeEach
    void setUp() {
        service = new OnboardingService(userRepository, credentialLifecycleService,
                credentialAuditService, new PhoneNumberNormalizer());
        lenient().when(userRepository.save(any(User.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(credentialLifecycleService.evaluate(any(User.class), any(Instant.class)))
                .thenAnswer(i -> evaluate(i.getArgument(0)));
    }

    private CredentialEvaluation evaluate(User user) {
        boolean rotation = user.isMustChangePassword();
        boolean incomplete = user.isProfileRequired()
                && (blank(user.getFullName()) || blank(user.getEmail()) || blank(user.getPhoneNumber()));
        List<String> missing = new ArrayList<>();
        if (rotation) missing.add("PASSWORD");
        if (incomplete) missing.add("PROFILE");
        return new CredentialEvaluation(rotation ? CredentialState.TEMPORARY : CredentialState.ACTIVE,
                rotation, false, incomplete, rotation || incomplete, List.copyOf(missing));
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private User gatedUser() {
        return User.builder().id(1L).username("root-user").accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(false).profileRequired(true)
                .credentialStateVersion(1L).build();
    }

    private OnboardingProfileRequest profile() {
        return new OnboardingProfileRequest("Ada N. Operator", "ada@example.org", "08012345678");
    }

    @Test
    void preCheckEmailTaken_returns409WithConflictingField() {
        when(userRepository.existsByEmailIgnoreCaseAndIdNot("ada@example.org", 1L)).thenReturn(true);

        ApiException error = assertThrows(ApiException.class,
                () -> service.updateProfile(gatedUser(), profile()));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("EMAIL_ALREADY_EXISTS", error.getCode());
        assertEquals("email", error.getDetails().get("conflictingField"));
        verify(userRepository, never()).save(any());
    }

    @Test
    void preCheckPhoneTaken_returns409WithConflictingField() {
        when(userRepository.existsByEmailIgnoreCaseAndIdNot("ada@example.org", 1L)).thenReturn(false);
        when(userRepository.existsByPhoneNumberAndIdNot("08012345678", 1L)).thenReturn(true);

        ApiException error = assertThrows(ApiException.class,
                () -> service.updateProfile(gatedUser(), profile()));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("PHONE_ALREADY_EXISTS", error.getCode());
        assertEquals("phone", error.getDetails().get("conflictingField"));
        verify(userRepository, never()).save(any());
    }

    @Test
    void concurrentEmailClash_returns409WithConflictingField() {
        when(userRepository.existsByEmailIgnoreCaseAndIdNot("ada@example.org", 1L))
                .thenReturn(false, true);
        when(userRepository.existsByPhoneNumberAndIdNot("08012345678", 1L)).thenReturn(false);
        when(userRepository.save(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("concurrent email clash"));

        ApiException error = assertThrows(ApiException.class,
                () -> service.updateProfile(gatedUser(), profile()));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("EMAIL_ALREADY_EXISTS", error.getCode());
        assertEquals("email", error.getDetails().get("conflictingField"));
    }

    @Test
    void concurrentPhoneClash_returns409WithConflictingField() {
        when(userRepository.existsByEmailIgnoreCaseAndIdNot("ada@example.org", 1L)).thenReturn(false);
        when(userRepository.existsByPhoneNumberAndIdNot("08012345678", 1L))
                .thenReturn(false, true);
        when(userRepository.save(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("concurrent phone clash"));

        ApiException error = assertThrows(ApiException.class,
                () -> service.updateProfile(gatedUser(), profile()));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("PHONE_ALREADY_EXISTS", error.getCode());
        assertEquals("phone", error.getDetails().get("conflictingField"));
    }

    @Test
    void concurrentUnattributedViolation_stays409WithoutLeak() {
        when(userRepository.existsByEmailIgnoreCaseAndIdNot("ada@example.org", 1L)).thenReturn(false);
        when(userRepository.existsByPhoneNumberAndIdNot("08012345678", 1L)).thenReturn(false);
        when(userRepository.save(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("non-contact constraint"));

        ApiException error = assertThrows(ApiException.class,
                () -> service.updateProfile(gatedUser(), profile()));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("PROFILE_CONFLICT", error.getCode());
    }

    @Test
    void concurrentClashWithClearedEmail_fallsBackToGeneric409() {
        // Covers the email-null side of the attribution probe: email was
        // explicitly cleared, so only the phone probe can attribute.
        User complete = User.builder().id(1L).username("root-user").accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(false).profileRequired(false)
                .fullName("Ada N. Operator").email("ada@example.org").phoneNumber("08012345678")
                .credentialStateVersion(1L).build();
        when(userRepository.existsByPhoneNumberAndIdNot("08012345678", 1L)).thenReturn(false);
        when(userRepository.save(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("concurrent clash"));

        ApiException error = assertThrows(ApiException.class, () -> service.updateProfile(complete,
                new OnboardingProfileRequest("Ada N. Operator", "", "08012345678")));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("PROFILE_CONFLICT", error.getCode());
    }

    @Test
    void concurrentClashWithClearedPhone_fallsBackToGeneric409() {
        // Covers the phone-null side of the attribution probe: phone was
        // explicitly cleared, the email re-probe misses, so generic 409.
        User complete = User.builder().id(1L).username("root-user").accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(false).profileRequired(false)
                .fullName("Ada N. Operator").email("ada@example.org").phoneNumber("08012345678")
                .credentialStateVersion(1L).build();
        when(userRepository.existsByEmailIgnoreCaseAndIdNot("ada@example.org", 1L)).thenReturn(false);
        when(userRepository.save(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("concurrent clash"));

        ApiException error = assertThrows(ApiException.class, () -> service.updateProfile(complete,
                new OnboardingProfileRequest("Ada N. Operator", "ada@example.org", "")));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("PROFILE_CONFLICT", error.getCode());
    }

    @Test
    void concurrentClashOnTransientUser_fallsBackToGeneric409() {
        // Covers the userId-null sides of the attribution probe: a transient
        // account has no id to probe with, so attribution is impossible and
        // the failure stays a generic 409.
        User transientUser = User.builder().username("root-user").accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(false).profileRequired(true).build();
        when(userRepository.save(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("concurrent clash"));

        ApiException error = assertThrows(ApiException.class,
                () -> service.updateProfile(transientUser, profile()));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("PROFILE_CONFLICT", error.getCode());
    }

    @Test
    void handlerFallback_mapsIntegrityViolationTo409() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn("/api/v1/auth/onboarding/profile");
        when(request.getHeader("X-Correlation-ID")).thenReturn("corr-1");

        ResponseEntity<ApiErrorResponse> response = handler.handleDataIntegrity(
                new DataIntegrityViolationException("late duplicate"), request);

        assertEquals(409, response.getStatusCode().value());
        assertEquals("PROFILE_CONFLICT", response.getBody().code());
        assertNull(response.getBody().details(),
                "the field-agnostic fallback must not invent an attribution");
    }
}
