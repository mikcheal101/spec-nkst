package com.mikkytrionze.auth.controller;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.user.api.OnboardingController;
import com.mikkytrionze.auth.user.api.request.OnboardingProfileRequest;
import com.mikkytrionze.auth.user.api.response.OnboardingStatusResponse;
import com.mikkytrionze.auth.user.application.service.CredentialAuditService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialEvaluation;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialState;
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
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * US3/T083. The onboarding controller is restricted to the caller's own identity. All
 * validation, uniqueness without disclosure, clear/re-arm, and non-gated-account rules are
 * exercised through the real service backed by stubbed persistence.
 */
@ExtendWith(MockitoExtension.class)
class OnboardingControllerTest {

    @Mock private UserRepository userRepository;
    @Mock private CredentialLifecycleService credentialLifecycleService;
    @Mock private CredentialAuditService credentialAuditService;

    private OnboardingController controller;
    private final UsernamePasswordAuthenticationToken authentication =
            new UsernamePasswordAuthenticationToken("root-user", null, List.of());

    @BeforeEach
    void setUp() {
        OnboardingService service = new OnboardingService(userRepository, credentialLifecycleService,
                credentialAuditService, new PhoneNumberNormalizer());
        controller = new OnboardingController(userRepository, service);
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
        CredentialState state = rotation ? CredentialState.TEMPORARY : CredentialState.ACTIVE;
        return new CredentialEvaluation(state, rotation, false, incomplete, rotation || incomplete,
                List.copyOf(missing));
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private User gatedRoot() {
        return User.builder().id(1L).username("root-user").accountStatus(AccountStatus.ACTIVE)
                .rootSuperAdmin(true).profileRequired(true).profileCompletedAt(null)
                .credentialStateVersion(2L).build();
    }

    private User completeRoot() {
        return User.builder().id(1L).username("root-user").accountStatus(AccountStatus.ACTIVE)
                .rootSuperAdmin(true).profileRequired(false).profileCompletedAt(Instant.parse("2026-01-01T00:00:00Z"))
                .fullName("Ada N. Operator").email("ada@example.org").phoneNumber("08012345678")
                .credentialStateVersion(4L).build();
    }

    private void authenticate(User user) {
        when(userRepository.findByUsername("root-user")).thenReturn(Optional.of(user));
    }

    @Test
    void returnsSavedValuesAndMissingRequirementsWithoutLeakingOtherState() {
        authenticate(gatedRoot());

        ResponseEntity<OnboardingStatusResponse> response = controller.status(authentication);

        assertEquals(200, response.getStatusCode().value());
        OnboardingStatusResponse body = response.getBody();
        assertNotNull(body);
        assertTrue(body.onboardingRequired());
        assertTrue(body.profileRequired());
        assertFalse(body.passwordChangeRequired());
        assertEquals(List.of("PROFILE"), body.missing());
        assertNull(body.fullName());
        assertNull(body.email());
        assertNull(body.phoneNumber());
    }

    @Test
    void rejectsUnauthenticatedCallBeforeLookup() {
        ApiException ex = assertThrows(ApiException.class, () -> controller.status(null));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        assertEquals("UNAUTHENTICATED", ex.getCode());
        verifyNoInteractions(userRepository);
    }

    @Test
    void savesCompleteProfileClearsGateAuditsOnceAndIncrementsEpoch() {
        User user = gatedRoot();
        authenticate(user);

        ResponseEntity<OnboardingStatusResponse> response = controller.updateProfile(
                new OnboardingProfileRequest(" Ada N. Operator ", "ADA@Example.ORG", "+234 (801) 234-5678"),
                authentication);

        assertEquals(200, response.getStatusCode().value());
        assertFalse(response.getBody().profileRequired());
        assertFalse(response.getBody().onboardingRequired());
        assertEquals(List.of(), response.getBody().missing());
        assertEquals("Ada N. Operator", user.getFullName());
        assertEquals("ada@example.org", user.getEmail());
        assertEquals("2348012345678", user.getPhoneNumber());
        assertNotNull(user.getProfileCompletedAt());
        assertEquals(3L, user.getCredentialStateVersion());
        verify(credentialAuditService).record(eq(CredentialAuditService.ONBOARDING_PROFILE_COMPLETED),
                eq(1L), eq("SUCCESS"), any(), eq(1L), eq("root-user"), any());
        verify(userRepository).save(user);
    }

    @Test
    void rejectsInvalidNameEmailAndPhoneTogetherWithoutWrites() {
        authenticate(gatedRoot());

        ApiException ex = assertThrows(ApiException.class, () -> controller.updateProfile(
                new OnboardingProfileRequest(" ", "not-an-email", "12ab"), authentication));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("VALIDATION_ERROR", ex.getCode());
        @SuppressWarnings("unchecked")
        List<Map<String, String>> fieldErrors = (List<Map<String, String>>) ex.getDetails().get("fieldErrors");
        assertEquals(List.of("fullName", "email", "phoneNumber"),
                fieldErrors.stream().map(m -> m.get("field")).toList());
        verify(userRepository, never()).save(any());
        verifyNoInteractions(credentialAuditService);
    }

    @Test
    void rejectsOverlongValuesWithoutWrites() {
        authenticate(gatedRoot());

        ApiException ex = assertThrows(ApiException.class, () -> controller.updateProfile(
                new OnboardingProfileRequest("n".repeat(256), "a@b.co", "0".repeat(33)), authentication));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        @SuppressWarnings("unchecked")
        List<Map<String, String>> fieldErrors = (List<Map<String, String>>) ex.getDetails().get("fieldErrors");
        assertEquals(List.of("fullName", "phoneNumber"),
                fieldErrors.stream().map(m -> m.get("field")).toList());
        verify(userRepository, never()).save(any());
    }

    @Test
    void rejectsEmailConflictWithoutDisclosingTheOtherAccount() {
        User user = gatedRoot();
        authenticate(user);
        when(userRepository.existsByEmailIgnoreCaseAndIdNot("ada@example.org", 1L)).thenReturn(true);

        ApiException ex = assertThrows(ApiException.class, () -> controller.updateProfile(
                new OnboardingProfileRequest("Ada", "ada@example.org", "08012345678"), authentication));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("EMAIL_ALREADY_EXISTS", ex.getCode());
        // T136: exact signal carries the conflicting field for client highlight.
        assertEquals("email", ex.getDetails().get("conflictingField"));
        assertFalse(ex.getMessage().toLowerCase().contains("root-user"));
        assertFalse(ex.getMessage().toLowerCase().contains("user "));
        verify(userRepository, never()).save(any());
    }

    @Test
    void rejectsPhoneConflictWithoutDisclosingTheOtherAccount() {
        User user = gatedRoot();
        authenticate(user);
        when(userRepository.existsByPhoneNumberAndIdNot("2348012345678", 1L)).thenReturn(true);

        ApiException ex = assertThrows(ApiException.class, () -> controller.updateProfile(
                new OnboardingProfileRequest("Ada", "ada@example.org", "+234 801 234 5678"), authentication));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("PHONE_ALREADY_EXISTS", ex.getCode());
        // T136: exact signal carries the conflicting field for client highlight.
        assertEquals("phone", ex.getDetails().get("conflictingField"));
        verify(userRepository, never()).save(any());
    }

    @Test
    void explicitEmptyClearFromCompleteProfileRearmsGateAndPreservesOtherValues() {
        User user = completeRoot();
        authenticate(user);

        ResponseEntity<OnboardingStatusResponse> response = controller.updateProfile(
                new OnboardingProfileRequest("Ada N. Operator", "", "08012345678"), authentication);

        assertEquals(200, response.getStatusCode().value());
        assertTrue(response.getBody().profileRequired());
        assertEquals(List.of("PROFILE"), response.getBody().missing());
        assertEquals("Ada N. Operator", user.getFullName());
        assertNull(user.getEmail());
        assertEquals("08012345678", user.getPhoneNumber());
        assertTrue(user.isProfileRequired());
        assertEquals(Instant.parse("2026-01-01T00:00:00Z"), user.getProfileCompletedAt());
        assertEquals(5L, user.getCredentialStateVersion());
        verify(credentialAuditService).record(eq(CredentialAuditService.ONBOARDING_PROFILE_INCOMPLETE),
                eq(1L), eq("SUCCESS"), any(), eq(1L), eq("root-user"), any());
    }

    @Test
    void emptyClearWhileAlreadyIncompleteIsRejectedWithStableCodeAndNoWrites() {
        User user = gatedRoot();
        user.setFullName("Ada");
        authenticate(user);

        ApiException ex = assertThrows(ApiException.class, () -> controller.updateProfile(
                new OnboardingProfileRequest("", "", ""), authentication));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("PROFILE_CLEAR_NOT_ALLOWED", ex.getCode());
        verify(userRepository, never()).save(any());
        verifyNoInteractions(credentialAuditService);
    }

    @Test
    void membersAndNonSuperAdminsAreNeverProfileGatedOrClearedIntoTheGate() {
        User member = User.builder().id(9L).username("root-user").accountStatus(AccountStatus.ACTIVE)
                .rootSuperAdmin(false).profileRequired(false).credentialStateVersion(1L).build();
        authenticate(member);

        ResponseEntity<OnboardingStatusResponse> status = controller.status(authentication);
        assertFalse(status.getBody().profileRequired());
        assertFalse(status.getBody().onboardingRequired());
        assertEquals(List.of(), status.getBody().missing());

        ResponseEntity<OnboardingStatusResponse> saved = controller.updateProfile(
                new OnboardingProfileRequest("", "member@example.org", ""), authentication);
        assertFalse(saved.getBody().profileRequired());
        assertFalse(saved.getBody().onboardingRequired());
        assertEquals(List.of(), saved.getBody().missing());
        assertFalse(member.isProfileRequired());
        assertNull(member.getFullName());
        assertEquals("member@example.org", member.getEmail());
        verifyNoInteractions(credentialAuditService);
    }

    @Test
    void doesNotTrustACallerSuppliedIdentity() {
        User user = gatedRoot();
        authenticate(user);

        controller.updateProfile(new OnboardingProfileRequest("Ada", "ada@example.org", "08012345678"),
                authentication);

        verify(userRepository).findByUsername("root-user");
        verify(userRepository, never()).findById(anyLong());
        assertEquals(1L, user.getId());
    }

    @Test
    void rejectsAnAuthenticationWithoutAName() {
        Authentication nameless = mock(Authentication.class);
        when(nameless.getName()).thenReturn(null);

        ApiException ex = assertThrows(ApiException.class, () -> controller.status(nameless));

        assertEquals("UNAUTHENTICATED", ex.getCode());
        verifyNoInteractions(userRepository);
    }

    @Test
    void rejectsAnAccountThatNoLongerExists() {
        when(userRepository.findByUsername("root-user")).thenReturn(Optional.empty());

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.status(authentication));

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        assertEquals("UNAUTHENTICATED", ex.getCode());
    }
}
