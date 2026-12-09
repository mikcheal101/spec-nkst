package com.mikkytrionze.churchmanagement.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.api.request.CommunicantEvidenceValidator;
import com.mikkytrionze.churchmanagement.member.api.response.CommunicantSubmissionResponse;
import com.mikkytrionze.churchmanagement.member.api.response.TierTransitionResponse;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Branch coverage for {@link MemberTierApprovalService}: church resolution,
 * the approver-target guard, profile/evidence approval, and the
 * TIER_APPROVAL_DENIED accounting on every denial inside the attempt.
 */
@ExtendWith(MockitoExtension.class)
class MemberTierApprovalServiceBranchTest {

    @Mock private MemberTierTransitionApplier applier;
    @Mock private TierScopeResolver scopeResolver;
    @Mock private SecurityUtils securityUtils;
    @Mock private MemberProfileRepository profileRepository;
    @Mock private MemberRepository memberRepository;
    @Mock private CommunicantEvidenceValidator evidenceValidator;
    @Mock private TierAuditEmitter auditEmitter;

    private static final TierScopeResolver.Actor ACTOR =
            new TierScopeResolver.Actor(2L, "clerk", "CLERK", "7");

    private MemberTierApprovalService service() {
        return new MemberTierApprovalService(applier, scopeResolver, securityUtils, profileRepository,
                memberRepository, evidenceValidator, auditEmitter);
    }

    private TierTransitionResponse canned() {
        return TierTransitionResponse.builder().memberId("5").churchId("7")
                .beforeTier("STANDARD_MEMBER").afterTier("VERIFIED_COMMUNICANT").version(2L)
                .correlationId("corr-9").build();
    }

    private Member actor(Long id) {
        Member actor = new Member();
        actor.setId(id);
        return actor;
    }

    @Test
    void approvalCommitsThroughApplier() {
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor(2L));
        MemberProfile profile = new MemberProfile();
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.of(profile));
        TierTransitionResponse expected = canned();
        when(applier.applyApprove(5L, 7L, 0L, null, ACTOR)).thenReturn(expected);

        assertThat(service().approveToVerified(5L, 7L, 0L)).isSameAs(expected);
        verify(evidenceValidator).validate(profile);
        verify(auditEmitter, never()).recordBlocked(any(), any(), any(), any());
    }

    @Test
    void selfApprovalDeniesAndAudits() {
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor(5L));

        assertThatThrownBy(() -> service().approveToVerified(5L, 7L, 0L))
                .isInstanceOf(TierDenialProblem.class);
        verify(auditEmitter).recordBlocked(ACTOR, 7L, 5L, "TIER_APPROVAL_DENIED");
    }

    @Test
    void superAdminBypassesSelfGuard() {
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        MemberProfile profile = new MemberProfile();
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.of(profile));
        TierTransitionResponse expected = canned();
        when(applier.applyApprove(5L, 7L, 0L, null, ACTOR)).thenReturn(expected);

        assertThat(service().approveToVerified(5L, 7L, 0L)).isSameAs(expected);
    }

    @Test
    void missingActorPassesSelfGuard() {
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        MemberProfile profile = new MemberProfile();
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.of(profile));
        TierTransitionResponse expected = canned();
        when(applier.applyApprove(5L, 7L, 0L, null, ACTOR)).thenReturn(expected);

        assertThat(service().approveToVerified(5L, 7L, 0L)).isSameAs(expected);
    }

    @Test
    void actorWithoutIdPassesSelfGuard() {
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor(null));
        MemberProfile profile = new MemberProfile();
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.of(profile));
        TierTransitionResponse expected = canned();
        when(applier.applyApprove(5L, 7L, 0L, null, ACTOR)).thenReturn(expected);

        assertThat(service().approveToVerified(5L, 7L, 0L)).isSameAs(expected);
    }

    @Test
    void nullTargetPassesSelfGuard() {
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor(2L));
        when(profileRepository.findByMemberId(null)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().approveToVerified(null, 7L, 0L))
                .isInstanceOf(TierDenialProblem.class);
        verify(auditEmitter).recordBlocked(ACTOR, 7L, null, "TIER_APPROVAL_DENIED");
    }

    @Test
    void missingProfileDeniesAndAudits() {
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor(2L));
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().approveToVerified(5L, 7L, 0L))
                .isInstanceOf(TierDenialProblem.class);
        verify(auditEmitter).recordBlocked(ACTOR, 7L, 5L, "TIER_APPROVAL_DENIED");
    }

    @Test
    void evidenceFailureDeniesAndAudits() {
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor(2L));
        MemberProfile profile = new MemberProfile();
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.of(profile));
        Mockito.doThrow(new TierDenialProblem()).when(evidenceValidator).validate(profile);

        assertThatThrownBy(() -> service().approveToVerified(5L, 7L, 0L))
                .isInstanceOf(TierDenialProblem.class);
        verify(auditEmitter).recordBlocked(ACTOR, 7L, 5L, "TIER_APPROVAL_DENIED");
    }

    @Test
    void churchResolvesFromStorage() {
        Member stored = new Member();
        stored.setId(5L);
        Church church = new Church();
        church.setId(7L);
        stored.setChurch(church);
        when(memberRepository.findById(5L)).thenReturn(Optional.of(stored));
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        MemberProfile profile = new MemberProfile();
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.of(profile));
        TierTransitionResponse expected = canned();
        when(applier.applyApprove(5L, 7L, 0L, null, ACTOR)).thenReturn(expected);

        assertThat(service().approveToVerified(5L, null, 0L)).isSameAs(expected);
    }

    @Test
    void churchResolutionWithoutChurchRowDeniesBeforeAudit() {
        Member stored = new Member();
        stored.setId(5L);
        when(memberRepository.findById(5L)).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> service().approveToVerified(5L, null, 0L))
                .isInstanceOf(TierDenialProblem.class);
        verify(auditEmitter, never()).recordBlocked(any(), any(), any(), any());
    }

    @Test
    void missingMemberDeniesBeforeAudit() {
        when(memberRepository.findById(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().approveToVerified(5L, null, 0L))
                .isInstanceOf(TierDenialProblem.class);
        verify(auditEmitter, never()).recordBlocked(any(), any(), any(), any());
    }

    private Member storedMember(Long id, Long churchId, Long tierVersion) {
        Member stored = new Member();
        stored.setId(id);
        if (churchId != null) {
            Church church = new Church();
            church.setId(churchId);
            stored.setChurch(church);
        }
        stored.setTierVersion(tierVersion);
        return stored;
    }

    @Test
    void submission_withCompleteEvidence_returnsSubmitted() {
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor(5L));
        when(memberRepository.findById(5L))
                .thenReturn(Optional.of(storedMember(5L, 7L, 4L)));
        MemberProfile profile = new MemberProfile();
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.of(profile));

        CommunicantSubmissionResponse response = service().submitCommunicant(7L);

        assertThat(response.getSubmissionStatus()).isEqualTo("SUBMITTED");
        assertThat(response.getMemberId()).isEqualTo("5");
        assertThat(response.getChurchId()).isEqualTo("7");
        assertThat(response.getVersion()).isEqualTo(4L);
        assertThat(response.getCorrelationId()).isNotBlank();
    }

    @Test
    void submission_withoutChurchId_usesMemberChurch() {
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor(5L));
        when(memberRepository.findById(5L))
                .thenReturn(Optional.of(storedMember(5L, 7L, 1L)));
        MemberProfile profile = new MemberProfile();
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.of(profile));

        CommunicantSubmissionResponse response = service().submitCommunicant(null);

        assertThat(response.getSubmissionStatus()).isEqualTo("SUBMITTED");
        assertThat(response.getChurchId()).isEqualTo("7");
    }

    @Test
    void submission_withIncompleteEvidence_returnsEvidenceIncomplete() {
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor(5L));
        when(memberRepository.findById(5L))
                .thenReturn(Optional.of(storedMember(5L, 7L, null)));
        MemberProfile profile = new MemberProfile();
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.of(profile));
        Mockito.doThrow(new TierDenialProblem()).when(evidenceValidator).validate(profile);

        CommunicantSubmissionResponse response = service().submitCommunicant(7L);

        assertThat(response.getSubmissionStatus()).isEqualTo("EVIDENCE_INCOMPLETE");
        assertThat(response.getVersion()).isEqualTo(0L);
    }

    @Test
    void submission_withoutProfile_returnsEvidenceIncomplete() {
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor(5L));
        when(memberRepository.findById(5L))
                .thenReturn(Optional.of(storedMember(5L, 7L, 1L)));
        when(profileRepository.findByMemberId(5L)).thenReturn(Optional.empty());
        Mockito.doThrow(new TierDenialProblem()).when(evidenceValidator).validate(null);

        CommunicantSubmissionResponse response = service().submitCommunicant(7L);

        assertThat(response.getSubmissionStatus()).isEqualTo("EVIDENCE_INCOMPLETE");
    }

    @Test
    void submission_withoutActor_denies() {
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);

        assertThatThrownBy(() -> service().submitCommunicant(7L))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void submission_withActorWithoutId_denies() {
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor(null));

        assertThatThrownBy(() -> service().submitCommunicant(7L))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void submission_withUnknownMember_denies() {
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor(5L));
        when(memberRepository.findById(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().submitCommunicant(7L))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void submission_withMemberWithoutChurch_denies() {
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor(5L));
        when(memberRepository.findById(5L))
                .thenReturn(Optional.of(storedMember(5L, null, 1L)));

        assertThatThrownBy(() -> service().submitCommunicant(7L))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void submission_withCrossChurchId_denies() {
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor(5L));
        when(memberRepository.findById(5L))
                .thenReturn(Optional.of(storedMember(5L, 7L, 1L)));

        assertThatThrownBy(() -> service().submitCommunicant(9L))
                .isInstanceOf(TierDenialProblem.class);
    }
}
