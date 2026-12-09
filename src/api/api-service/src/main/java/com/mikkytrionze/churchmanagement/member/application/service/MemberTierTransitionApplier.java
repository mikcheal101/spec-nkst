package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.api.request.CommunicantEvidenceValidator;
import com.mikkytrionze.churchmanagement.member.api.response.TierTransitionResponse;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;

/**
 * Tier transition edges. Each edge loads the row under a write lock, checks
 * the expected version, enforces its guard, and commits with audit.
 */
@Service
@RequiredArgsConstructor
public class MemberTierTransitionApplier {

    private final MemberTierTransitionSupport support;
    private final MemberProfileRepository profileRepository;
    private final MemberTierUpgradeValidator upgradeValidator;
    private final CommunicantEvidenceValidator evidenceValidator;

    /** Guest to Standard Member after complete onboarding validation. */
    @Transactional
    public TierTransitionResponse applyUpgrade(Long targetId, Long churchId, Long expectedVersion,
                                               Map<String, Object> evidence, TierScopeResolver.Actor actor) {
        Member member = support.loadForUpdate(targetId, churchId);
        support.checkVersion(member, expectedVersion);
        if (support.tierOf(member) != MemberTier.GUEST) {
            throw new TierDenialProblem();
        }
        upgradeValidator.validateUpgrade(member, evidence);
        member.setTier(MemberTier.STANDARD_MEMBER);
        return support.commit(member, MemberTier.GUEST.name(),
                MemberTier.STANDARD_MEMBER.name(), "TIER_UPGRADED", actor, churchId);
    }

    /** Standard Member to Verified Communicant after evidence approval. */
    @Transactional
    public TierTransitionResponse applyApprove(Long targetId, Long churchId, Long expectedVersion,
                                               Map<String, Object> evidence, TierScopeResolver.Actor actor) {
        Member member = support.loadForUpdate(targetId, churchId);
        support.checkVersion(member, expectedVersion);
        if (support.tierOf(member) != MemberTier.STANDARD_MEMBER) {
            throw new TierDenialProblem();
        }
        if (evidence != null) {
            evidenceValidator.validateEvidence(evidence);
        } else {
            MemberProfile profile = profileRepository.findByMemberId(targetId).orElseThrow(TierDenialProblem::new);
            evidenceValidator.validate(profile);
        }
        member.setTier(MemberTier.VERIFIED_COMMUNICANT);
        return support.commit(member, MemberTier.STANDARD_MEMBER.name(),
                MemberTier.VERIFIED_COMMUNICANT.name(), "TIER_APPROVED", actor, churchId);
    }

    /** Any tier to suspension with Guest-level access. */
    @Transactional
    public TierTransitionResponse applySuspend(Long targetId, Long churchId, Long expectedVersion,
                                               String reason, TierScopeResolver.Actor actor) {
        Member member = support.loadForUpdate(targetId, churchId);
        support.checkVersion(member, expectedVersion);
        if (member.isSuspended() || member.isRevoked()) {
            throw new TierDenialProblem();
        }
        MemberTier before = support.tierOf(member);
        member.setSuspended(true);
        member.setSuspendedAt(Instant.now());
        member.setSuspendedBy(actor.userId());
        return support.commit(member, before.name(), before.name(), "TIER_SUSPENDED", actor, churchId);
    }

    /**
     * Downgrade by one or more tiers. A suspended member reads as Guest-level
     * access until lift, so downgrading under suspension denies with 403. The
     * 409 TIER_VERSION_CONFLICT stays reserved for optimistic-locking
     * mismatches; this denial audits as ESCALATION_BLOCKED like the rest.
     */
    @Transactional
    public TierTransitionResponse applyDowngrade(Long targetId, Long churchId, Long expectedVersion,
                                                 String reason, String targetTier, TierScopeResolver.Actor actor) {
        Member member = support.loadForUpdate(targetId, churchId);
        support.checkVersion(member, expectedVersion);
        if (member.isRevoked()) {
            throw new TierDenialProblem();
        }
        if (member.isSuspended()) {
            throw new TierDenialProblem();
        }
        MemberTier target = support.parseTargetTier(targetTier, support.tierOf(member));
        if (support.tierOf(member).ordinal() <= target.ordinal()) {
            throw new TierDenialProblem();
        }
        MemberTier before = support.tierOf(member);
        member.setTier(target);
        return support.commit(member, before.name(), target.name(), "TIER_DOWNGRADED", actor, churchId);
    }

    /** Any tier to revocation with no access. The stored tier is kept. */
    @Transactional
    public TierTransitionResponse applyRevoke(Long targetId, Long churchId, Long expectedVersion,
                                              String reason, TierScopeResolver.Actor actor) {
        Member member = support.loadForUpdate(targetId, churchId);
        support.checkVersion(member, expectedVersion);
        if (member.isRevoked()) {
            throw new TierDenialProblem();
        }
        MemberTier before = support.tierOf(member);
        member.setRevoked(true);
        member.setRevokedAt(Instant.now());
        member.setRevokedBy(actor.userId());
        member.setSuspended(false);
        return support.commit(member, before.name(),
                MemberTierTransitionSupport.NONE_TIER, "TIER_REVOKED", actor, churchId);
    }

    /** Suspension or revocation lift restoring the stored tier. */
    @Transactional
    public TierTransitionResponse applyReinstate(Long targetId, Long churchId,
                                                 Long expectedVersion, TierScopeResolver.Actor actor) {
        Member member = support.loadForUpdate(targetId, churchId);
        support.checkVersion(member, expectedVersion);
        if (!member.isSuspended() && !member.isRevoked()) {
            throw new TierDenialProblem();
        }
        boolean wasRevoked = member.isRevoked();
        MemberTier restored = support.tierOf(member);
        member.setSuspended(false);
        member.setSuspendedAt(null);
        member.setRevoked(false);
        member.setRevokedAt(null);
        member.setTier(restored);
        return support.commit(member,
                wasRevoked ? MemberTierTransitionSupport.NONE_TIER : restored.name(),
                restored.name(), "TIER_REINSTATED", actor, churchId);
    }

    /**
     * Revoked to Guest re-invite. The six-operation transition contract names
     * this path REINSTATE: re-invite is its REVOKED to GUEST variant and emits
     * TIER_REINSTATED, not a seventh event type. The emitted type stays fixed.
     */
    @Transactional
    public TierTransitionResponse applyReInvite(Long targetId, Long churchId,
                                                Long expectedVersion, TierScopeResolver.Actor actor) {
        Member member = support.loadForUpdate(targetId, churchId);
        support.checkVersion(member, expectedVersion);
        if (!member.isRevoked()) {
            throw new TierDenialProblem();
        }
        MemberTier before = support.tierOf(member);
        member.setTier(MemberTier.GUEST);
        member.setRevoked(false);
        member.setRevokedAt(null);
        return support.commit(member, before.name(), MemberTier.GUEST.name(), "TIER_REINSTATED", actor, churchId);
    }
}
