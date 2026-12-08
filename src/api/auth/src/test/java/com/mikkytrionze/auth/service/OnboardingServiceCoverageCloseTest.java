package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.user.api.request.OnboardingProfileRequest;
import com.mikkytrionze.auth.user.application.service.CredentialAuditService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.application.service.OnboardingService;
import com.mikkytrionze.auth.user.application.service.PhoneNumberNormalizer;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Coverage-close tests for {@link OnboardingService#normalize}: the canonicalizer
 * failure without a message (fallback error branch) and the null/blank field inputs.
 */
@ExtendWith(MockitoExtension.class)
class OnboardingServiceCoverageCloseTest {

    @Mock UserRepository userRepository;
    @Mock CredentialLifecycleService credentialLifecycleService;
    @Mock CredentialAuditService credentialAuditService;
    @Mock PhoneNumberNormalizer phoneNumberNormalizer;

    private OnboardingService service;

    @BeforeEach
    void setUp() {
        service = new OnboardingService(userRepository, credentialLifecycleService,
                credentialAuditService, phoneNumberNormalizer);
    }

    private User gatedUser() {
        return User.builder().id(1L).username("member")
                .accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(false)
                .profileRequired(true)
                .fullName("Member One")
                .email("member@example.com")
                .phoneNumber("233240000001")
                .credentialStateVersion(2L)
                .build();
    }

    @Test
    void updateProfile_canonicalizerFailureWithoutMessage_usesFallbackError() {
        User user = gatedUser();
        when(phoneNumberNormalizer.normalize("abc")).thenThrow(new IllegalArgumentException());

        ApiException error = assertThrows(ApiException.class, () -> service.updateProfile(
                user, new OnboardingProfileRequest("Member One", "member@example.com", "abc")));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        assertEquals("VALIDATION_ERROR", error.getCode());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void updateProfile_nullAndBlankFields_reportRequiredAndBlankSeparately() {
        User user = gatedUser();
        when(phoneNumberNormalizer.normalize("not a phone!")).thenReturn("233240000001");

        ApiException error = assertThrows(ApiException.class, () -> service.updateProfile(
                user, new OnboardingProfileRequest(null, "   ", "not a phone!")));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        assertEquals("VALIDATION_ERROR", error.getCode());
        verify(userRepository, never()).save(any(User.class));
    }
}
