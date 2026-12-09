package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Onboarding prerequisite validator. The Guest to Standard Member upgrade
 * permits only after complete member onboarding validation. The server-side
 * profile completion flag is authoritative. Client evidence never overrides
 * it.
 */
@Service
@RequiredArgsConstructor
public class MemberTierUpgradeValidator {

    private final MemberProfileRepository profileRepository;

    /** Validates upgrade prerequisites for one guest. Fails closed. */
    public void validateUpgrade(Member member, Map<String, Object> evidence) {
        if (member == null || member.isSuspended() || member.isRevoked()) {
            throw new TierDenialProblem();
        }
        // Client evidence is necessary but not sufficient; the server flag decides.
        if (evidence != null && !isAffirmed(evidence.get("onboardingComplete"))) {
            throw new TierDenialProblem();
        }
        if (!isOnboardingComplete(member.getId())) {
            throw new TierDenialProblem();
        }
    }

    private boolean isAffirmed(Object value) {
        if (value instanceof Boolean affirmed) {
            return affirmed;
        }
        return value instanceof String text && "true".equalsIgnoreCase(text.trim());
    }

    /** Server-side onboarding completion for one member. */
    public boolean isOnboardingComplete(Long memberId) {
        if (memberId == null) {
            return false;
        }
        return profileRepository.findByMemberId(memberId)
                .map(profile -> profile.isCompletionFlag())
                .orElse(false);
    }
}
