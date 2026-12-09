package com.mikkytrionze.churchmanagement.member.domain.service;

import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import com.mikkytrionze.churchmanagement.shared.security.MemberTierGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Communicant-only access guard. A Standard Member never reaches
 * communicant-only items and receives 403 Forbidden without data. Tier and
 * the per-item eligibility flag re-check server-side on each request.
 */
@Service
@RequiredArgsConstructor
public class TierAccessGuard {

    private final MemberTierGuard tierGuard;

    /** Guest-level access: revoked members are denied, everyone else passes. */
    public MemberTier requireGuestAccess(Long memberId, Long churchId) {
        return tierGuard.requireMinimum(memberId, churchId, MemberTier.GUEST);
    }

    /**
     * Standard access: Guests are denied. A Standard Member passes only when
     * the per-item eligibility flag is true. Verified Communicants pass.
     */
    public MemberTier requireStandardAccess(Long memberId, Long churchId, boolean eligibleStandard) {
        MemberTier effective = tierGuard.requireMinimum(memberId, churchId, MemberTier.GUEST);
        if (effective == MemberTier.GUEST) {
            throw new TierDenialProblem();
        }
        if (effective == MemberTier.STANDARD_MEMBER && !eligibleStandard) {
            throw new TierDenialProblem();
        }
        return effective;
    }

    /** Communicant-only access: only Verified Communicants pass. */
    public MemberTier requireCommunicantAccess(Long memberId, Long churchId) {
        return tierGuard.requireMinimum(memberId, churchId, MemberTier.VERIFIED_COMMUNICANT);
    }
}
