package com.mikkytrionze.churchmanagement.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.api.response.MeTierResponse;
import com.mikkytrionze.churchmanagement.member.api.response.TierTransitionResponse;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import com.mikkytrionze.churchmanagement.shared.exception.TierValidationException;
import com.mikkytrionze.churchmanagement.shared.security.MemberTierGuard;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Branch tests for church resolution and the caller-tier read. */
@ExtendWith(MockitoExtension.class)
class MemberTierTransitionServiceChurchCallerTierBranchTest {

    @Mock private MemberTierTransitionApplier applier;
    @Mock private MemberTierTransitionSupport support;
    @Mock private TierScopeResolver scopeResolver;
    @Mock private SecurityUtils securityUtils;
    @Mock private TierAuditEmitter auditEmitter;
    @Mock private MemberRepository memberRepository;

    private static final TierScopeResolver.Actor ACTOR =
            new TierScopeResolver.Actor(2L, "clerk", "CLERK", "7");

    private MemberTierTransitionService service() {
        return new MemberTierTransitionService(applier, support, scopeResolver, securityUtils, auditEmitter,
                memberRepository, new MemberTierGuard(memberRepository));
    }

    private TierTransitionResponse canned() {
        return TierTransitionResponse.builder().memberId("5").churchId("7")
                .beforeTier("GUEST").afterTier("STANDARD_MEMBER").version(1L)
                .correlationId("corr-1").build();
    }

    @Test
    void convenienceMethodsResolveChurchFromStorage() {
        Member stored = new Member();
        stored.setId(5L);
        Church church = new Church();
        church.setId(7L);
        stored.setChurch(church);
        when(memberRepository.findById(5L)).thenReturn(Optional.of(stored));
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);
        TierTransitionResponse expected = canned();
        when(applier.applyUpgrade(5L, 7L, 0L, null, ACTOR)).thenReturn(expected);

        assertThat(service().upgradeToStandard(5L, null, 0L, null)).isSameAs(expected);
    }

    @Test
    void approveToVerifiedDelegates() {
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);
        TierTransitionResponse expected = canned();
        when(applier.applyApprove(5L, 7L, 0L, null, ACTOR)).thenReturn(expected);

        assertThat(service().approveToVerified(5L, 7L, 0L)).isSameAs(expected);
    }

    @Test
    void suspendDowngradeRevokeReinstateAndReInviteDelegate() {
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(scopeResolver.currentActor(9L)).thenReturn(ACTOR);
        when(support.requireReason("cause")).thenReturn("cause");
        TierTransitionResponse expected = canned();
        when(applier.applySuspend(5L, 7L, 0L, "cause", ACTOR)).thenReturn(expected);
        when(applier.applyDowngrade(5L, 7L, 0L, "cause", "GUEST", ACTOR)).thenReturn(expected);
        when(applier.applyRevoke(5L, 7L, 0L, "cause", ACTOR)).thenReturn(expected);
        when(applier.applyReinstate(5L, 7L, 0L, ACTOR)).thenReturn(expected);
        when(applier.applyReInvite(5L, 7L, 0L, ACTOR)).thenReturn(expected);
        when(applier.applyUpgrade(5L, 9L, 0L, null, ACTOR)).thenReturn(expected);

        assertThat(service().suspend(5L, 7L, 0L, "cause")).isSameAs(expected);
        assertThat(service().downgrade(5L, 7L, 0L, "GUEST", "cause")).isSameAs(expected);
        assertThat(service().revoke(5L, 7L, 0L, "cause")).isSameAs(expected);
        assertThat(service().reinstate(5L, 7L, 0L)).isSameAs(expected);
        assertThat(service().reInvite(5L, 7L, 0L)).isSameAs(expected);
        assertThat(service().upgradeToStandard(5L, 9L, 0L, null)).isSameAs(expected);
    }

    @Test
    void reinstateAndReInviteResolveChurchFromStorage() {
        Member stored = new Member();
        stored.setId(5L);
        Church church = new Church();
        church.setId(7L);
        stored.setChurch(church);
        when(memberRepository.findById(5L)).thenReturn(Optional.of(stored));
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);
        TierTransitionResponse expected = canned();
        when(applier.applyReinstate(5L, 7L, 0L, ACTOR)).thenReturn(expected);
        when(applier.applyReInvite(5L, 7L, 0L, ACTOR)).thenReturn(expected);

        assertThat(service().reinstate(5L, null, 0L)).isSameAs(expected);
        assertThat(service().reInvite(5L, null, 0L)).isSameAs(expected);
    }

    @Test
    void guardedEdgesResolveChurchFromStorage() {
        Member stored = new Member();
        stored.setId(5L);
        Church church = new Church();
        church.setId(7L);
        stored.setChurch(church);
        when(memberRepository.findById(5L)).thenReturn(Optional.of(stored));
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(support.requireReason("cause")).thenReturn("cause");
        TierTransitionResponse expected = canned();
        when(applier.applyApprove(5L, 7L, 0L, null, ACTOR)).thenReturn(expected);
        when(applier.applySuspend(5L, 7L, 0L, "cause", ACTOR)).thenReturn(expected);
        when(applier.applyDowngrade(5L, 7L, 0L, "cause", "GUEST", ACTOR)).thenReturn(expected);
        when(applier.applyRevoke(5L, 7L, 0L, "cause", ACTOR)).thenReturn(expected);

        assertThat(service().approveToVerified(5L, null, 0L)).isSameAs(expected);
        assertThat(service().suspend(5L, null, 0L, "cause")).isSameAs(expected);
        assertThat(service().downgrade(5L, null, 0L, "GUEST", "cause")).isSameAs(expected);
        assertThat(service().revoke(5L, null, 0L, "cause")).isSameAs(expected);
    }

    @Test
    void convenienceMethodsRespectExplicitChurch() {
        when(scopeResolver.currentActor(9L)).thenReturn(ACTOR);
        TierTransitionResponse expected = canned();
        when(applier.applyReinstate(5L, 9L, 0L, ACTOR)).thenReturn(expected);

        assertThat(service().reinstate(5L, 9L, 0L)).isSameAs(expected);
        verify(memberRepository, never()).findById(anyLong());
    }

    @Test
    void suspendDowngradeAndRevokeValidateReasons() {
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(support.requireReason(any())).thenAnswer(invocation -> {
            String reason = invocation.getArgument(0);
            if (reason == null || reason.isBlank()) {
                throw new TierValidationException("A reason is required for this operation");
            }
            return reason;
        });

        assertThatThrownBy(() -> service().suspend(5L, 7L, 0L, " "))
                .isInstanceOf(TierValidationException.class);
        assertThatThrownBy(() -> service().downgrade(5L, 7L, 0L, "GUEST", null))
                .isInstanceOf(TierValidationException.class);
        assertThatThrownBy(() -> service().revoke(5L, 7L, 0L, null))
                .isInstanceOf(TierValidationException.class);
    }

    @Test
    void churchResolutionFailsWithoutChurchRow() {
        Member stored = new Member();
        stored.setId(5L);
        when(memberRepository.findById(5L)).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> service().upgradeToStandard(5L, null, 0L, null))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void churchResolutionFailsWithoutMember() {
        when(memberRepository.findById(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().approveToVerified(5L, null, 0L))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void callerTierRequiresMember() {
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);

        assertThatThrownBy(() -> service().currentCallerTier())
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void callerTierRequiresMemberId() {
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(new Member());

        assertThatThrownBy(() -> service().currentCallerTier())
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void callerTierRequiresStoredRow() {
        Member actor = new Member();
        actor.setId(5L);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor);
        when(memberRepository.findById(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().currentCallerTier())
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void callerTierDefaultsAndEchoesStoredFacts() {
        Member actor = new Member();
        actor.setId(5L);
        Member stored = new Member();
        stored.setId(5L);
        stored.setTier(null);
        stored.setTierVersion(null);
        stored.setSuspended(true);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor);
        when(memberRepository.findById(5L)).thenReturn(Optional.of(stored));

        MeTierResponse response = service().currentCallerTier();

        assertThat(response.getMemberId()).isEqualTo(5L);
        assertThat(response.getChurchId()).isNull();
        assertThat(response.getTier()).isEqualTo(MemberTier.GUEST.name());
        assertThat(response.isSuspended()).isTrue();
        assertThat(response.getVersion()).isEqualTo(0L);
    }

    @Test
    void callerTierReturnsStoredTierAndChurch() {
        Member actor = new Member();
        actor.setId(5L);
        Member stored = new Member();
        stored.setId(5L);
        stored.setTier(MemberTier.VERIFIED_COMMUNICANT);
        stored.setTierVersion(4L);
        Church church = new Church();
        church.setId(7L);
        stored.setChurch(church);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor);
        when(memberRepository.findById(5L)).thenReturn(Optional.of(stored));

        MeTierResponse response = service().currentCallerTier();

        assertThat(response.getTier()).isEqualTo(MemberTier.VERIFIED_COMMUNICANT.name());
        assertThat(response.getChurchId()).isEqualTo(7L);
        assertThat(response.getVersion()).isEqualTo(4L);
        assertThat(response.isSuspended()).isFalse();
    }

    @Test
    void callerTierDeniesRevokedOverlay() {
        // Revocation keeps the stored tier: the /me/tier read must still deny.
        Member actor = new Member();
        actor.setId(5L);
        Member stored = new Member();
        stored.setId(5L);
        stored.setTier(MemberTier.GUEST);
        stored.setTierVersion(3L);
        stored.setRevoked(true);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor);
        when(memberRepository.findById(5L)).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> service().currentCallerTier())
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void callerTierDeniesRevokedDespiteStoredTier() {
        // The overlay keeps any stored tier: revocation denies regardless.
        Member actor = new Member();
        actor.setId(5L);
        Member stored = new Member();
        stored.setId(5L);
        stored.setTier(MemberTier.VERIFIED_COMMUNICANT);
        stored.setTierVersion(4L);
        stored.setRevoked(true);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor);
        when(memberRepository.findById(5L)).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> service().currentCallerTier())
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void callerTierMapsSuspendedToGuest() {
        // Suspension keeps the stored tier: the read reports Guest-level access.
        Member actor = new Member();
        actor.setId(5L);
        Member stored = new Member();
        stored.setId(5L);
        stored.setTier(MemberTier.VERIFIED_COMMUNICANT);
        stored.setTierVersion(4L);
        stored.setSuspended(true);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor);
        when(memberRepository.findById(5L)).thenReturn(Optional.of(stored));

        MeTierResponse response = service().currentCallerTier();

        assertThat(response.getTier()).isEqualTo(MemberTier.GUEST.name());
        assertThat(response.isSuspended()).isTrue();
        assertThat(response.getVersion()).isEqualTo(4L);
    }
}
