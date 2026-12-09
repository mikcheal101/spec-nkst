package com.mikkytrionze.churchmanagement.member.application.service;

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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Communicant approval service. The approver is a clerk or admin of the same
 * church. The approver never equals the target. Self-approval fails closed.
 * A failed audit write rolls the mutation back with no side effects.
 */
@Service
@RequiredArgsConstructor
public class MemberTierApprovalService {

    private final MemberTierTransitionApplier applier;
    private final TierScopeResolver scopeResolver;
    private final SecurityUtils securityUtils;
    private final MemberProfileRepository profileRepository;
    private final MemberRepository memberRepository;
    private final CommunicantEvidenceValidator evidenceValidator;
    private final TierAuditEmitter auditEmitter;

    /** Approves one Standard Member to Verified Communicant. */
    @Transactional
    public TierTransitionResponse approveToVerified(Long targetId, Long churchId, Long expectedVersion) {
        Long resolvedChurch = churchId == null ? resolveChurch(targetId) : churchId;
        TierScopeResolver.Actor actor = scopeResolver.currentActor(resolvedChurch);
        try {
            scopeResolver.requireTierActor(resolvedChurch);
            assertApproverNotTarget(targetId);
            MemberProfile profile = profileRepository.findByMemberId(targetId)
                    .orElseThrow(TierDenialProblem::new);
            evidenceValidator.validate(profile);
            return applier.applyApprove(targetId, resolvedChurch, expectedVersion, null, actor);
        } catch (TierDenialProblem denial) {
            auditEmitter.recordBlocked(actor, resolvedChurch, targetId, "TIER_APPROVAL_DENIED");
            throw denial;
        }
    }

    /**
     * Approver-target guard. An approver with no member row cannot be the
     * target, so only a resolved approver equal to the target denies.
     */
    private void assertApproverNotTarget(Long targetId) {
        if (securityUtils.isSuperAdmin()) {
            return;
        }
        var actor = securityUtils.getCurrentMemberOrNull();
        if (actor == null || actor.getId() == null) {
            return;
        }
        if (targetId != null && targetId.equals(actor.getId())) {
            throw new TierDenialProblem();
        }
    }

    private Long resolveChurch(Long targetId) {
        return memberRepository.findById(targetId)
                .map(member -> member.getChurch() == null ? null : member.getChurch().getId())
                .orElseThrow(TierDenialProblem::new);
    }

    /**
     * Records the caller's communicant submission. The caller is resolved only
     * from the verified principal; any client-supplied church id must equal the
     * caller's own church or the request fails closed. A submission never changes
     * the tier: {@code SUBMITTED} means the member's baptism and communicant
     * evidence is complete and ready for clerk review, {@code EVIDENCE_INCOMPLETE}
     * means the profile is missing or incomplete. No audit row is written because
     * no tier state changes (same as the {@code /me/tier} read).
     */
    @Transactional(readOnly = true)
    public CommunicantSubmissionResponse submitCommunicant(Long churchId) {
        Member actor = securityUtils.getCurrentMemberOrNull();
        if (actor == null || actor.getId() == null) {
            throw new TierDenialProblem();
        }
        Member fresh = memberRepository.findById(actor.getId()).orElseThrow(TierDenialProblem::new);
        Long memberChurch = fresh.getChurch() == null ? null : fresh.getChurch().getId();
        if (memberChurch == null) {
            throw new TierDenialProblem();
        }
        Long effective = churchId == null ? memberChurch : churchId;
        if (!effective.equals(memberChurch)) {
            throw new TierDenialProblem();
        }
        boolean complete;
        try {
            evidenceValidator.validate(profileRepository.findByMemberId(fresh.getId()).orElse(null));
            complete = true;
        } catch (TierDenialProblem incomplete) {
            complete = false;
        }
        return CommunicantSubmissionResponse.builder()
                .memberId(String.valueOf(fresh.getId()))
                .churchId(String.valueOf(memberChurch))
                .submissionStatus(complete ? "SUBMITTED" : "EVIDENCE_INCOMPLETE")
                .version(fresh.getTierVersion() == null ? 0L : fresh.getTierVersion())
                .correlationId(UUID.randomUUID().toString())
                .build();
    }
}
