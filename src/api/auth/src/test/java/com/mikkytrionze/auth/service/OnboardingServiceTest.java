package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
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

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * US3/T084. Password rotation and profile completion are independent requirements; either
 * order completes onboarding. Completeness is derived only for explicitly gated accounts.
 */
@ExtendWith(MockitoExtension.class)
class OnboardingServiceTest {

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

    private User user(boolean rotation, boolean profileRequired) {
        return User.builder().id(1L).username("root-user").accountStatus(AccountStatus.ACTIVE)
                .rootSuperAdmin(true).mustChangePassword(rotation).profileRequired(profileRequired)
                .credentialStateVersion(1L).build();
    }

    private OnboardingProfileRequest profile() {
        return new OnboardingProfileRequest("Ada N. Operator", "ada@example.org", "08012345678");
    }

    @Test
    void bothRequirementsAreIndependentAndReportedTogether() {
        OnboardingStatusResponse status = service.status(user(true, true));

        assertTrue(status.onboardingRequired());
        assertTrue(status.passwordChangeRequired());
        assertTrue(status.profileRequired());
        assertEquals(List.of("PASSWORD", "PROFILE"), status.missing());
    }

    @Test
    void completingProfileFirstLeavesPasswordRequirement() {
        User user = user(true, true);

        OnboardingStatusResponse afterProfile = service.updateProfile(user, profile());

        assertTrue(afterProfile.onboardingRequired());
        assertTrue(afterProfile.passwordChangeRequired());
        assertFalse(afterProfile.profileRequired());
        assertEquals(List.of("PASSWORD"), afterProfile.missing());

        user.setMustChangePassword(false);
        OnboardingStatusResponse afterPassword = service.status(user);
        assertFalse(afterPassword.onboardingRequired());
        assertEquals(List.of(), afterPassword.missing());
    }

    @Test
    void completingPasswordFirstLeavesProfileRequirement() {
        User user = user(true, true);
        user.setMustChangePassword(false);

        OnboardingStatusResponse beforeProfile = service.status(user);
        assertTrue(beforeProfile.onboardingRequired());
        assertEquals(List.of("PROFILE"), beforeProfile.missing());

        OnboardingStatusResponse afterProfile = service.updateProfile(user, profile());
        assertFalse(afterProfile.onboardingRequired());
        assertEquals(List.of(), afterProfile.missing());
    }

    @Test
    void completionIsAuditedExactlyOnceEvenWhenResaved() {
        User user = user(false, true);

        service.updateProfile(user, profile());
        service.updateProfile(user, profile());

        verify(credentialAuditService, times(1)).record(eq(CredentialAuditService.ONBOARDING_PROFILE_COMPLETED),
                eq(1L), eq("SUCCESS"), any(), eq(1L), eq("root-user"), any());
        verify(credentialAuditService, never()).record(eq(CredentialAuditService.ONBOARDING_PROFILE_INCOMPLETE),
                anyLong(), any(), any(), anyLong(), any(), any());
    }

    @Test
    void profileCompletionDoesNotRequireAMemberOrChurch() {
        User user = user(false, true);

        OnboardingStatusResponse status = service.updateProfile(user, profile());

        assertFalse(status.onboardingRequired());
        assertEquals("Ada N. Operator", user.getFullName());
        assertEquals("ada@example.org", user.getEmail());
        assertEquals("08012345678", user.getPhoneNumber());
        verify(userRepository).save(user);
    }

    @Test
    void completenessIsDerivedOnlyForProfileRequiredAccounts() {
        User member = user(false, false);

        OnboardingStatusResponse status = service.status(member);
        assertFalse(status.profileRequired());
        assertEquals(List.of(), status.missing());

        service.updateProfile(member, new OnboardingProfileRequest("", "", ""));
        assertFalse(member.isProfileRequired());
        assertFalse(status.onboardingRequired());
    }

    @Test
    void uniquenessChecksExcludeTheCallersOwnAccount() {
        User user = user(false, true);
        when(userRepository.existsByEmailIgnoreCaseAndIdNot("ada@example.org", 1L)).thenReturn(false);
        when(userRepository.existsByPhoneNumberAndIdNot("08012345678", 1L)).thenReturn(false);

        service.updateProfile(user, profile());

        verify(userRepository).existsByEmailIgnoreCaseAndIdNot("ada@example.org", 1L);
        verify(userRepository).existsByPhoneNumberAndIdNot("08012345678", 1L);
    }

    @Test
    void profileChangesNeverAlterRootSuperAdminOrAccountStatus() {
        User user = user(false, true);

        service.updateProfile(user, profile());
        service.updateProfile(user, new OnboardingProfileRequest("Ada N. Operator", "", "08012345678"));

        assertTrue(user.isRootSuperAdmin());
        assertEquals(AccountStatus.ACTIVE, user.getAccountStatus());
        assertEquals(1L, user.getId());
    }

    @Test
    void reArmingPreservesCompletionHistoryAndIncrementsTheCredentialEpoch() {
        User user = user(false, true);
        service.updateProfile(user, profile());
        Instant completedAt = user.getProfileCompletedAt();
        long epoch = user.getCredentialStateVersion();

        OnboardingStatusResponse rearmed = service.updateProfile(user,
                new OnboardingProfileRequest("Ada N. Operator", "", "08012345678"));

        assertNotNull(completedAt);
        assertEquals(completedAt, user.getProfileCompletedAt());
        assertEquals(epoch + 1, user.getCredentialStateVersion());
        assertTrue(rearmed.profileRequired());
        assertEquals(List.of("PROFILE"), rearmed.missing());
    }

    @Test
    void aMissingRequestBodyIsRejected() {
        ApiException ex = assertThrows(ApiException.class,
                () -> service.updateProfile(user(false, true), null));

        assertEquals("VALIDATION_ERROR", ex.getCode());
        verify(userRepository, never()).save(any());
    }

    @Test
    void missingFieldsAreReportedTogether() {
        ApiException ex = assertThrows(ApiException.class,
                () -> service.updateProfile(user(false, true),
                        new OnboardingProfileRequest(null, null, null)));

        assertEquals("VALIDATION_ERROR", ex.getCode());
        @SuppressWarnings("unchecked")
        List<Map<String, String>> fieldErrors =
                (List<Map<String, String>>) ex.getDetails().get("fieldErrors");
        assertEquals(List.of("fullName", "email", "phoneNumber"),
                fieldErrors.stream().map(e -> e.get("field")).toList());
        assertEquals("This field is required", fieldErrors.get(0).get("message"));
        verify(userRepository, never()).save(any());
    }

    @Test
    void blankInvalidAndUnparsableValuesAreReportedWithReasons() {
        ApiException ex = assertThrows(ApiException.class,
                () -> service.updateProfile(user(false, true),
                        new OnboardingProfileRequest("   ", "not-an-email", "---")));

        @SuppressWarnings("unchecked")
        List<Map<String, String>> fieldErrors =
                (List<Map<String, String>>) ex.getDetails().get("fieldErrors");
        assertEquals("This field must not be blank", fieldErrors.get(0).get("message"));
        assertEquals("Enter a valid email address", fieldErrors.get(1).get("message"));
        assertEquals("Enter a valid phone number", fieldErrors.get(2).get("message"));
        verify(userRepository, never()).save(any());
    }

    @Test
    void anAccountWithoutAnIdSkipsTheUniquenessLookups() {
        User user = User.builder().username("new-user").accountStatus(AccountStatus.ACTIVE)
                .profileRequired(true).credentialStateVersion(0L).build();

        service.updateProfile(user, profile());

        verify(userRepository, never()).existsByEmailIgnoreCaseAndIdNot(any(), anyLong());
        verify(userRepository, never()).existsByPhoneNumberAndIdNot(any(), anyLong());
        verify(userRepository).save(user);
    }

    @Test
    void clearingAllFieldsFromACompleteProfileRearmsTheGate() {
        User user = user(false, false);
        user.setProfileCompletedAt(Instant.parse("2026-01-01T00:00:00Z"));
        user.setFullName("Ada N. Operator");
        user.setEmail("ada@example.org");
        user.setPhoneNumber("08012345678");

        OnboardingStatusResponse rearmed = service.updateProfile(user,
                new OnboardingProfileRequest("", "", ""));

        assertTrue(rearmed.profileRequired());
        assertNull(user.getFullName());
        assertNull(user.getEmail());
        assertNull(user.getPhoneNumber());
        assertEquals(2L, user.getCredentialStateVersion());
        verify(credentialAuditService).record(eq(CredentialAuditService.ONBOARDING_PROFILE_INCOMPLETE),
                eq(1L), eq("SUCCESS"), eq("PROFILE_INCOMPLETE"), eq(1L), eq("root-user"),
                eq("{\"cleared\":[\"fullName\",\"email\",\"phoneNumber\"]}"));
    }

    @Test
    void clearingAnIncompleteNonGatedProfileNeverArmsTheGate() {
        User user = user(false, false);
        user.setFullName("Ada");

        OnboardingStatusResponse status = service.updateProfile(user,
                new OnboardingProfileRequest("", "", ""));

        assertFalse(user.isProfileRequired());
        assertFalse(status.profileRequired());
        verify(credentialAuditService, never()).record(eq(CredentialAuditService.ONBOARDING_PROFILE_INCOMPLETE),
                anyLong(), any(), any(), anyLong(), any(), any());
    }

    @Test
    void aProfileRequiredAccountThatIsAlreadyCompleteNeedsNoSecondAudit() {
        User user = user(false, true);
        user.setFullName("Ada N. Operator");
        user.setEmail("ada@example.org");
        user.setPhoneNumber("08012345678");

        OnboardingStatusResponse status = service.updateProfile(user, profile());

        assertFalse(user.isProfileRequired());
        assertFalse(status.profileRequired());
        verify(credentialAuditService, times(1)).record(eq(CredentialAuditService.ONBOARDING_PROFILE_COMPLETED),
                eq(1L), eq("SUCCESS"), any(), eq(1L), eq("root-user"), any());
    }

    @Test
    void clearingOnlyThePhoneRearmsTheGateFromACompleteProfile() {
        User user = user(false, false);
        user.setProfileCompletedAt(Instant.parse("2026-01-01T00:00:00Z"));
        user.setFullName("Ada N. Operator");
        user.setEmail("ada@example.org");
        user.setPhoneNumber("08012345678");

        OnboardingStatusResponse rearmed = service.updateProfile(user,
                new OnboardingProfileRequest("Ada N. Operator", "ada@example.org", ""));

        assertTrue(rearmed.profileRequired());
        assertNull(user.getPhoneNumber());
        assertEquals("Ada N. Operator", user.getFullName());
        assertEquals("ada@example.org", user.getEmail());
        verify(credentialAuditService).record(eq(CredentialAuditService.ONBOARDING_PROFILE_INCOMPLETE),
                eq(1L), eq("SUCCESS"), eq("PROFILE_INCOMPLETE"), eq(1L), eq("root-user"),
                eq("{\"cleared\":[\"phoneNumber\"]}"));
    }

    @Test
    void clearingAFieldFromAnAlreadyGatedProfileDoesNotRearmOrIncrementAgain() {
        User user = user(false, true);
        user.setProfileCompletedAt(Instant.parse("2026-01-01T00:00:00Z"));
        user.setFullName("Ada N. Operator");
        user.setEmail("ada@example.org");
        user.setPhoneNumber("08012345678");
        long epoch = user.getCredentialStateVersion();

        service.updateProfile(user, new OnboardingProfileRequest("Ada N. Operator", "", "08012345678"));

        assertTrue(user.isProfileRequired());
        assertEquals(epoch, user.getCredentialStateVersion());
        verify(credentialAuditService, never()).record(eq(CredentialAuditService.ONBOARDING_PROFILE_INCOMPLETE),
                anyLong(), any(), any(), anyLong(), any(), any());
    }

    @Test
    void clearingANonGatedProfileWithoutCompletionHistoryDoesNotArmTheGate() {
        User user = user(false, false);
        user.setFullName("Ada N. Operator");
        user.setEmail("ada@example.org");
        user.setPhoneNumber("08012345678");

        service.updateProfile(user, new OnboardingProfileRequest("Ada N. Operator", "", "08012345678"));

        assertFalse(user.isProfileRequired());
        assertNull(user.getEmail());
    }

    @Test
    void aBlankPhoneIsIncompleteEvenWhenTheNameIsPresent() {
        User user = user(false, true);
        user.setFullName("Ada N. Operator");
        user.setEmail("ada@example.org");
        user.setPhoneNumber("   ");

        OnboardingStatusResponse status = service.updateProfile(user, profile());

        assertEquals("Ada N. Operator", user.getFullName());
        assertFalse(status.profileRequired());
    }

    @Test
    void aMissingEmailShortCircuitsTheCompletenessCheck() {
        User user = user(false, true);
        user.setFullName("Ada N. Operator");
        user.setPhoneNumber("08012345678");

        CredentialEvaluation evaluation = evaluate(user);

        assertTrue(evaluation.profileIncomplete());
        assertEquals(List.of("PROFILE"), evaluation.onboardingMissing());
    }
}
