package com.mikkytrionze.churchmanagement.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.api.request.CommunicantEvidenceValidator;
import com.mikkytrionze.churchmanagement.member.api.response.TierTransitionResponse;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Branch tests for upgrade and approve edges of the applier. */
@ExtendWith(MockitoExtension.class)
class MemberTierTransitionApplierUpgradeApproveBranchTest {

    @Mock private MemberTierTransitionSupport support;
    @Mock private MemberProfileRepository profileRepository;
    @Mock private MemberTierUpgradeValidator upgradeValidator;
    @Mock private CommunicantEvidenceValidator evidenceValidator;

    private static final TierScopeResolver.Actor ACTOR =
            new TierScopeResolver.Actor(2L, "clerk", "CLERK", "7");

    private MemberTierTransitionApplier applier() {
        return new MemberTierTransitionApplier(support, profileRepository, upgradeValidator, evidenceValidator);
    }

    private Member member(MemberTier tier) {
        Member member = new Member();
        member.setId(5L);
        member.setTier(tier);
        member.setTierVersion(0L);
        return member;
    }

    private TierTransitionResponse canned() {
        return TierTransitionResponse.builder().memberId("5").churchId("7")
                .beforeTier("GUEST").afterTier("STANDARD_MEMBER").version(1L)
                .correlationId("corr-1").build();
    }

    @Test
    void upgradeDeniesNonGuest() {
        Member stored = member(MemberTier.STANDARD_MEMBER);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);
        when(support.tierOf(stored)).thenReturn(MemberTier.STANDARD_MEMBER);

        assertThatThrownBy(() -> applier().applyUpgrade(5L, 7L, 0L, Map.of(), ACTOR))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void upgradeCommitsGuest() {
        Member stored = member(MemberTier.GUEST);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);
        when(support.tierOf(stored)).thenReturn(MemberTier.GUEST);
        doNothing().when(upgradeValidator).validateUpgrade(stored, Map.of());
        TierTransitionResponse expected = canned();
        when(support.commit(any(), any(), any(), any(), any(), any())).thenReturn(expected);
        Map<String, Object> evidence = Map.of();

        assertThat(applier().applyUpgrade(5L, 7L, 0L, evidence, ACTOR)).isSameAs(expected);
        assertThat(stored.getTier()).isEqualTo(MemberTier.STANDARD_MEMBER);
        verify(support).checkVersion(stored, 0L);
        verify(upgradeValidator).validateUpgrade(stored, evidence);
    }

    @Test
    void approveDeniesNonStandard() {
        Member stored = member(MemberTier.GUEST);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);
        when(support.tierOf(stored)).thenReturn(MemberTier.GUEST);

        assertThatThrownBy(() -> applier().applyApprove(5L, 7L, 0L, null, ACTOR))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void approveValidatesSuppliedEvidence() {
        Member stored = member(MemberTier.STANDARD_MEMBER);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);
        when(support.tierOf(stored)).thenReturn(MemberTier.STANDARD_MEMBER);
        TierTransitionResponse expected = canned();
        when(support.commit(any(), any(), any(), any(), any(), any())).thenReturn(expected);
        Map<String, Object> evidence = Map.of("baptism", "APPROVED");

        assertThat(applier().applyApprove(5L, 7L, 0L, evidence, ACTOR)).isSameAs(expected);
        assertThat(stored.getTier()).isEqualTo(MemberTier.VERIFIED_COMMUNICANT);
        verify(evidenceValidator).validateEvidence(evidence);
    }

    @Test
    void approveValidatesStoredProfile() {
        Member stored = member(MemberTier.STANDARD_MEMBER);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);
        when(support.tierOf(stored)).thenReturn(MemberTier.STANDARD_MEMBER);
        MemberProfile profile = new MemberProfile();
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.of(profile));
        TierTransitionResponse expected = canned();
        when(support.commit(any(), any(), any(), any(), any(), any())).thenReturn(expected);

        assertThat(applier().applyApprove(5L, 7L, 0L, null, ACTOR)).isSameAs(expected);
        verify(evidenceValidator).validate(profile);
    }

    @Test
    void approveDeniesWithoutProfile() {
        Member stored = member(MemberTier.STANDARD_MEMBER);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);
        when(support.tierOf(stored)).thenReturn(MemberTier.STANDARD_MEMBER);
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> applier().applyApprove(5L, 7L, 0L, null, ACTOR))
                .isInstanceOf(TierDenialProblem.class);
    }
}
