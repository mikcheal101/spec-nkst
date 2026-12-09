package com.mikkytrionze.churchmanagement.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.api.request.CommunicantEvidenceValidator;
import com.mikkytrionze.churchmanagement.member.api.response.TierTransitionResponse;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Branch tests for suspend, downgrade, revoke, reinstate, and re-invite edges. */
@ExtendWith(MockitoExtension.class)
class MemberTierTransitionApplierStatusTransitionsBranchTest {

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
    void suspendDeniesSuspended() {
        Member stored = member(MemberTier.STANDARD_MEMBER);
        stored.setSuspended(true);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);

        assertThatThrownBy(() -> applier().applySuspend(5L, 7L, 0L, "reason", ACTOR))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void suspendDeniesRevoked() {
        Member stored = member(MemberTier.STANDARD_MEMBER);
        stored.setRevoked(true);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);

        assertThatThrownBy(() -> applier().applySuspend(5L, 7L, 0L, "reason", ACTOR))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void suspendMarksMember() {
        Member stored = member(MemberTier.STANDARD_MEMBER);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);
        when(support.tierOf(stored)).thenReturn(MemberTier.STANDARD_MEMBER);
        TierTransitionResponse expected = canned();
        when(support.commit(any(), any(), any(), any(), any(), any())).thenReturn(expected);

        assertThat(applier().applySuspend(5L, 7L, 0L, "reason", ACTOR)).isSameAs(expected);
        assertThat(stored.isSuspended()).isTrue();
        assertThat(stored.getSuspendedAt()).isNotNull();
        assertThat(stored.getSuspendedBy()).isEqualTo(2L);
    }

    @Test
    void downgradeDeniesRevoked() {
        Member stored = member(MemberTier.VERIFIED_COMMUNICANT);
        stored.setRevoked(true);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);

        assertThatThrownBy(() -> applier().applyDowngrade(5L, 7L, 0L, "reason", "GUEST", ACTOR))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void downgradeDeniesSuspended() {
        Member stored = member(MemberTier.VERIFIED_COMMUNICANT);
        stored.setSuspended(true);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);

        assertThatThrownBy(() -> applier().applyDowngrade(5L, 7L, 0L, "reason", "GUEST", ACTOR))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void downgradeDeniesLateralMove() {
        Member stored = member(MemberTier.STANDARD_MEMBER);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);
        when(support.tierOf(stored)).thenReturn(MemberTier.STANDARD_MEMBER);
        when(support.parseTargetTier("STANDARD_MEMBER", MemberTier.STANDARD_MEMBER))
                .thenReturn(MemberTier.STANDARD_MEMBER);

        assertThatThrownBy(() -> applier().applyDowngrade(5L, 7L, 0L, "reason", "STANDARD_MEMBER", ACTOR))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void downgradeCommitsLowerTier() {
        Member stored = member(MemberTier.VERIFIED_COMMUNICANT);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);
        when(support.tierOf(stored)).thenReturn(MemberTier.VERIFIED_COMMUNICANT);
        when(support.parseTargetTier(null, MemberTier.VERIFIED_COMMUNICANT))
                .thenReturn(MemberTier.STANDARD_MEMBER);
        TierTransitionResponse expected = canned();
        when(support.commit(any(), any(), any(), any(), any(), any())).thenReturn(expected);

        assertThat(applier().applyDowngrade(5L, 7L, 0L, "reason", null, ACTOR)).isSameAs(expected);
        assertThat(stored.getTier()).isEqualTo(MemberTier.STANDARD_MEMBER);
    }

    @Test
    void revokeDeniesAlreadyRevoked() {
        Member stored = member(MemberTier.GUEST);
        stored.setRevoked(true);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);

        assertThatThrownBy(() -> applier().applyRevoke(5L, 7L, 0L, "reason", ACTOR))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void revokeMarksRevoked() {
        Member stored = member(MemberTier.STANDARD_MEMBER);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);
        when(support.tierOf(stored)).thenReturn(MemberTier.STANDARD_MEMBER);
        TierTransitionResponse expected = canned();
        when(support.commit(any(), any(), any(), any(), any(), any())).thenReturn(expected);

        assertThat(applier().applyRevoke(5L, 7L, 0L, "reason", ACTOR)).isSameAs(expected);
        assertThat(stored.isRevoked()).isTrue();
        assertThat(stored.isSuspended()).isFalse();
        assertThat(stored.getRevokedAt()).isNotNull();
        assertThat(stored.getRevokedBy()).isEqualTo(2L);
        verify(support).commit(any(), any(), any(), any(), any(), any());
    }

    @Test
    void reinstateDeniesActiveMember() {
        Member stored = member(MemberTier.STANDARD_MEMBER);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);

        assertThatThrownBy(() -> applier().applyReinstate(5L, 7L, 0L, ACTOR))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void reinstateLiftsSuspension() {
        Member stored = member(MemberTier.STANDARD_MEMBER);
        stored.setSuspended(true);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);
        when(support.tierOf(stored)).thenReturn(MemberTier.STANDARD_MEMBER);
        TierTransitionResponse expected = canned();
        when(support.commit(any(), any(), any(), any(), any(), any())).thenReturn(expected);

        assertThat(applier().applyReinstate(5L, 7L, 0L, ACTOR)).isSameAs(expected);
        assertThat(stored.isSuspended()).isFalse();
        assertThat(stored.getSuspendedAt()).isNull();
        assertThat(stored.isRevoked()).isFalse();
    }

    @Test
    void reinstateLiftsRevocation() {
        Member stored = member(MemberTier.GUEST);
        stored.setRevoked(true);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);
        when(support.tierOf(stored)).thenReturn(MemberTier.GUEST);
        TierTransitionResponse expected = canned();
        when(support.commit(any(), any(), any(), any(), any(), any())).thenReturn(expected);

        assertThat(applier().applyReinstate(5L, 7L, 0L, ACTOR)).isSameAs(expected);
        assertThat(stored.isRevoked()).isFalse();
        assertThat(stored.getRevokedAt()).isNull();
    }

    @Test
    void reInviteDeniesNonRevoked() {
        Member stored = member(MemberTier.GUEST);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);

        assertThatThrownBy(() -> applier().applyReInvite(5L, 7L, 0L, ACTOR))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void reInviteRestoresGuest() {
        Member stored = member(MemberTier.STANDARD_MEMBER);
        stored.setRevoked(true);
        when(support.loadForUpdate(5L, 7L)).thenReturn(stored);
        when(support.tierOf(stored)).thenReturn(MemberTier.STANDARD_MEMBER);
        TierTransitionResponse expected = canned();
        when(support.commit(any(), any(), any(), any(), any(), any())).thenReturn(expected);

        assertThat(applier().applyReInvite(5L, 7L, 0L, ACTOR)).isSameAs(expected);
        assertThat(stored.getTier()).isEqualTo(MemberTier.GUEST);
        assertThat(stored.isRevoked()).isFalse();
        assertThat(stored.getRevokedAt()).isNull();
    }
}
