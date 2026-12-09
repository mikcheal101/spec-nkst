package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.api.request.TierTransitionRequest;
import com.mikkytrionze.churchmanagement.member.api.response.MeTierResponse;
import com.mikkytrionze.churchmanagement.member.api.response.TierTransitionResponse;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.enums.TierOperation;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import com.mikkytrionze.churchmanagement.shared.exception.TierValidationException;
import com.mikkytrionze.churchmanagement.shared.security.MemberTierGuard;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Tier transition entrypoints. Each entrypoint records exactly one
 * ESCALATION_BLOCKED audit row on denial and none on version conflicts.
 * Cores apply the edge; this service owns the denial accounting.
 */
@Service
@RequiredArgsConstructor
public class MemberTierTransitionService {

    private final MemberTierTransitionApplier applier;
    private final MemberTierTransitionSupport support;
    private final TierScopeResolver scopeResolver;
    private final SecurityUtils securityUtils;
    private final TierAuditEmitter auditEmitter;
    private final MemberRepository memberRepository;
    private final MemberTierGuard tierGuard;

    /** Generic contract entrypoint handling every permitted operation. */
    @Transactional
    public TierTransitionResponse transition(TierTransitionRequest request) {
        requireRequest(request);
        TierScopeResolver.Actor actor = scopeResolver.currentActor(request.getChurchId());
        return guarded(actor, request.getChurchId(), request.getTargetMemberId(), () ->
                switch (request.getOperation()) {
                    case UPGRADE_TO_STANDARD -> applier.applyUpgrade(request.getTargetMemberId(),
                            request.getChurchId(), request.getExpectedVersion(), request.getEvidence(), actor);
                    case APPROVE_TO_VERIFIED -> applier.applyApprove(request.getTargetMemberId(),
                            request.getChurchId(), request.getExpectedVersion(), request.getEvidence(), actor);
                    case SUSPEND -> applier.applySuspend(request.getTargetMemberId(), request.getChurchId(),
                            request.getExpectedVersion(), effectiveReason(request), actor);
                    case DOWNGRADE -> applier.applyDowngrade(request.getTargetMemberId(), request.getChurchId(),
                            request.getExpectedVersion(), effectiveReason(request),
                            effectiveTargetTier(request), actor);
                    case REVOKE -> applier.applyRevoke(request.getTargetMemberId(), request.getChurchId(),
                            request.getExpectedVersion(), effectiveReason(request), actor);
                    case REINSTATE -> applier.applyReinstate(request.getTargetMemberId(),
                            request.getChurchId(), request.getExpectedVersion(), actor);
                });
    }

    /** Guest to Standard Member after complete onboarding validation. */
    @Transactional
    public TierTransitionResponse upgradeToStandard(Long targetId, Long churchId,
                                                    Long expectedVersion, Map<String, Object> evidence) {
        Long resolved = churchId == null ? resolveChurch(targetId) : churchId;
        TierScopeResolver.Actor actor = scopeResolver.currentActor(resolved);
        return guarded(actor, resolved, targetId,
                () -> applier.applyUpgrade(targetId, resolved, expectedVersion, evidence, actor));
    }

    /** Standard Member to Verified Communicant after evidence approval. */
    @Transactional
    public TierTransitionResponse approveToVerified(Long targetId, Long churchId, Long expectedVersion) {
        Long resolved = churchId == null ? resolveChurch(targetId) : churchId;
        TierScopeResolver.Actor actor = scopeResolver.currentActor(resolved);
        return guarded(actor, resolved, targetId,
                () -> applier.applyApprove(targetId, resolved, expectedVersion, null, actor));
    }

    /** Suspends one member to Guest-level access. */
    @Transactional
    public TierTransitionResponse suspend(Long targetId, Long churchId, Long expectedVersion, String reason) {
        Long resolved = churchId == null ? resolveChurch(targetId) : churchId;
        TierScopeResolver.Actor actor = scopeResolver.currentActor(resolved);
        return guarded(actor, resolved, targetId, () -> applier.applySuspend(
                targetId, resolved, expectedVersion, support.requireReason(reason), actor));
    }

    /** Downgrades one member by one or more tiers. */
    @Transactional
    public TierTransitionResponse downgrade(Long targetId, Long churchId,
                                            Long expectedVersion, String targetTier, String reason) {
        Long resolved = churchId == null ? resolveChurch(targetId) : churchId;
        TierScopeResolver.Actor actor = scopeResolver.currentActor(resolved);
        return guarded(actor, resolved, targetId, () -> applier.applyDowngrade(
                targetId, resolved, expectedVersion, support.requireReason(reason), targetTier, actor));
    }

    /** Revokes all access including audience ALL. */
    @Transactional
    public TierTransitionResponse revoke(Long targetId, Long churchId, Long expectedVersion, String reason) {
        Long resolved = churchId == null ? resolveChurch(targetId) : churchId;
        TierScopeResolver.Actor actor = scopeResolver.currentActor(resolved);
        return guarded(actor, resolved, targetId, () -> applier.applyRevoke(
                targetId, resolved, expectedVersion, support.requireReason(reason), actor));
    }

    /** Lifts suspension or revocation and restores the stored tier. */
    @Transactional
    public TierTransitionResponse reinstate(Long targetId, Long churchId, Long expectedVersion) {
        Long resolved = churchId == null ? resolveChurch(targetId) : churchId;
        TierScopeResolver.Actor actor = scopeResolver.currentActor(resolved);
        return guarded(actor, resolved, targetId,
                () -> applier.applyReinstate(targetId, resolved, expectedVersion, actor));
    }

    /** Re-invites a revoked member as Guest. */
    @Transactional
    public TierTransitionResponse reInvite(Long targetId, Long churchId, Long expectedVersion) {
        Long resolved = churchId == null ? resolveChurch(targetId) : churchId;
        TierScopeResolver.Actor actor = scopeResolver.currentActor(resolved);
        return guarded(actor, resolved, targetId,
                () -> applier.applyReInvite(targetId, resolved, expectedVersion, actor));
    }

    /** Current caller tier re-checked from server-side data. Never a token tier. */
    @Transactional(readOnly = true)
    public MeTierResponse currentCallerTier() {
        Member actor = securityUtils.getCurrentMemberOrNull();
        if (actor == null || actor.getId() == null) {
            throw new TierDenialProblem();
        }
        Member fresh = memberRepository.findById(actor.getId()).orElseThrow(TierDenialProblem::new);
        // Revocation keeps the stored tier, so honor the overlay: revoked denies, suspended reads Guest.
        MemberTier tier = tierGuard.effectiveTier(fresh);
        return MeTierResponse.builder()
                .memberId(fresh.getId())
                .churchId(fresh.getChurch() == null ? null : fresh.getChurch().getId())
                .tier(tier.name())
                .suspended(fresh.isSuspended())
                .version(fresh.getTierVersion() == null ? 0L : fresh.getTierVersion())
                .build();
    }

    private Long resolveChurch(Long targetId) {
        return memberRepository.findById(targetId)
                .map(member -> member.getChurch() == null ? null : member.getChurch().getId())
                .orElseThrow(TierDenialProblem::new);
    }

    private TierTransitionResponse guarded(TierScopeResolver.Actor actor, Long churchId,
                                           Long targetId, Supplier<TierTransitionResponse> action) {
        try {
            return action.get();
        } catch (TierDenialProblem denial) {
            auditEmitter.recordBlocked(actor, churchId, targetId, "TIER_DENIED");
            throw denial;
        }
    }

    private void requireRequest(TierTransitionRequest request) {
        if (request == null || request.getTargetMemberId() == null
                || request.getChurchId() == null || request.getOperation() == null
                || request.getExpectedVersion() == null) {
            throw new TierValidationException("targetMemberId, churchId, operation, and expectedVersion are required");
        }
    }

    private String effectiveReason(TierTransitionRequest request) {
        String reason = request.getReason();
        if ((reason == null || reason.isBlank()) && request.getEvidence() != null) {
            Object nested = request.getEvidence().get("reason");
            if (nested instanceof String text && !text.isBlank()) {
                reason = text;
            }
        }
        if (reason == null || reason.isBlank()) {
            if (request.getOperation() == TierOperation.SUSPEND
                    || request.getOperation() == TierOperation.DOWNGRADE
                    || request.getOperation() == TierOperation.REVOKE) {
                throw new TierValidationException("A reason is required for this operation");
            }
            return null;
        }
        return reason;
    }

    private String effectiveTargetTier(TierTransitionRequest request) {
        if (request.getEvidence() != null) {
            Object nested = request.getEvidence().get("targetTier");
            if (nested instanceof String text && !text.isBlank()) {
                return text;
            }
        }
        return null;
    }
}
