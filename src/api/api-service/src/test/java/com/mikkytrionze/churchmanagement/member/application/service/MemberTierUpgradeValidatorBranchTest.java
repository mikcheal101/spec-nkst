package com.mikkytrionze.churchmanagement.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Branch coverage for {@link MemberTierUpgradeValidator}: fail-closed member
 * states, affirmed/denied client evidence in boolean and text forms, and the
 * mandatory server-side onboarding check.
 */
@ExtendWith(MockitoExtension.class)
class MemberTierUpgradeValidatorBranchTest {

    @Mock private MemberProfileRepository profileRepository;

    private MemberTierUpgradeValidator validator() {
        return new MemberTierUpgradeValidator(profileRepository);
    }

    private Member member() {
        Member member = new Member();
        member.setId(5L);
        return member;
    }

    private MemberProfile profile(boolean complete) {
        MemberProfile profile = new MemberProfile();
        profile.setMemberId(5L);
        profile.setCompletionFlag(complete);
        return profile;
    }

    @Test
    void nullMemberDenies() {
        assertThatThrownBy(() -> validator().validateUpgrade(null, null))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void suspendedMemberDenies() {
        Member member = member();
        member.setSuspended(true);

        assertThatThrownBy(() -> validator().validateUpgrade(member, null))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void revokedMemberDenies() {
        Member member = member();
        member.setRevoked(true);

        assertThatThrownBy(() -> validator().validateUpgrade(member, null))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void affirmedBooleanEvidenceWithServerCompletionPasses() {
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.of(profile(true)));

        validator().validateUpgrade(member(), Map.of("onboardingComplete", true));
    }

    @Test
    void affirmedTextEvidenceWithServerCompletionPasses() {
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.of(profile(true)));

        validator().validateUpgrade(member(), Map.of("onboardingComplete", " TRUE "));
    }

    @Test
    void affirmedBooleanEvidenceWithServerIncompletionDenies() {
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.of(profile(false)));

        assertThatThrownBy(() -> validator().validateUpgrade(member(), Map.of("onboardingComplete", true)))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void affirmedTextEvidenceWithServerIncompletionDenies() {
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.of(profile(false)));

        assertThatThrownBy(() -> validator().validateUpgrade(member(), Map.of("onboardingComplete", " TRUE ")))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void affirmedEvidenceWithMissingProfileDenies() {
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> validator().validateUpgrade(member(), Map.of("onboardingComplete", true)))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void deniedBooleanEvidenceFails() {
        assertThatThrownBy(() -> validator().validateUpgrade(member(), Map.of("onboardingComplete", false)))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void deniedTextEvidenceFails() {
        assertThatThrownBy(() -> validator().validateUpgrade(member(), Map.of("onboardingComplete", "no")))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void missingEvidenceKeyFails() {
        assertThatThrownBy(() -> validator().validateUpgrade(member(), Map.of()))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void nonTextEvidenceFails() {
        assertThatThrownBy(() -> validator().validateUpgrade(member(), Map.of("onboardingComplete", 1)))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void serverSideCompletionPassesWithoutEvidence() {
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.of(profile(true)));

        validator().validateUpgrade(member(), null);
    }

    @Test
    void serverSideIncompletionFails() {
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.of(profile(false)));

        assertThatThrownBy(() -> validator().validateUpgrade(member(), null))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void missingProfileFails() {
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> validator().validateUpgrade(member(), null))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void onboardingCompleteReflectsTheStoredFlag() {
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.of(profile(true)));
        when(profileRepository.findByMemberId(6L)).thenReturn(Optional.of(profile(false)));
        when(profileRepository.findByMemberId(7L)).thenReturn(Optional.empty());

        assertThat(validator().isOnboardingComplete(5L)).isTrue();
        assertThat(validator().isOnboardingComplete(6L)).isFalse();
        assertThat(validator().isOnboardingComplete(7L)).isFalse();
        assertThat(validator().isOnboardingComplete(null)).isFalse();
    }
}
