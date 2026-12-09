package com.mikkytrionze.churchmanagement.shared.security;

import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Uncached tier guard. Every protected request re-checks the tier from
 * authoritative server-side data. No cached tier and no stale token tier is
 * ever honored. A denied existing member and a nonexistent member receive
 * the identical denial.
 */
@Component
@RequiredArgsConstructor
public class MemberTierGuard {

    private final MemberRepository memberRepository;

    /**
     * Effective tier for one member in one church. Suspension reads as
     * Guest-level access. Revocation denies every resource.
     */
    public MemberTier effectiveTier(Long memberId, Long churchId) {
        Member member = loadInScope(memberId, churchId);
        return effectiveTier(member);
    }

    /** Requires at least the given tier for one member in one church. */
    public MemberTier requireMinimum(Long memberId, Long churchId, MemberTier minimum) {
        MemberTier effective = effectiveTier(memberId, churchId);
        if (effective.ordinal() < minimum.ordinal()) {
            throw new TierDenialProblem();
        }
        return effective;
    }

    /** Effective tier for an already loaded member. Revocation denies. */
    public MemberTier effectiveTier(Member member) {
        if (member == null || member.isRevoked()) {
            throw new TierDenialProblem();
        }
        if (member.isSuspended()) {
            return MemberTier.GUEST;
        }
        return member.getTier() == null ? MemberTier.GUEST : member.getTier();
    }

    private Member loadInScope(Long memberId, Long churchId) {
        if (memberId == null || churchId == null) {
            throw new TierDenialProblem();
        }
        Member member = memberRepository.findById(memberId).orElseThrow(TierDenialProblem::new);
        if (member.getChurch() == null || !churchId.equals(member.getChurch().getId())) {
            throw new TierDenialProblem();
        }
        return member;
    }
}
