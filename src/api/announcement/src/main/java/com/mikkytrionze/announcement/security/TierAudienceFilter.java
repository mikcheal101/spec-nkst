package com.mikkytrionze.announcement.security;

import com.mikkytrionze.announcement.domain.model.Announcement;
import com.mikkytrionze.announcement.domain.model.Audience;
import org.springframework.stereotype.Component;

/**
 * Pure audience filter for the tier matrix. Targeted items open only when
 * the per-item eligibility flag is true. Communicant-only items open only
 * for Verified Communicants. Suspended members keep Guest-level access.
 * Revoked members see nothing.
 */
@Component
public class TierAudienceFilter {

    public boolean isVisible(Announcement announcement, TierContext context) {
        if (announcement == null || context == null || context.revoked()) {
            return false;
        }
        MemberTier tier = context.suspended() ? MemberTier.GUEST : context.tier();
        Audience audience = announcement.getAudience() == null ? Audience.ALL : announcement.getAudience();
        return switch (audience) {
            case ALL -> true;
            case TARGETED -> (tier == MemberTier.STANDARD_MEMBER
                    || tier == MemberTier.VERIFIED_COMMUNICANT)
                    && announcement.isEligibleStandard();
            case COMMUNICANT_ONLY -> tier == MemberTier.VERIFIED_COMMUNICANT;
        };
    }

    public boolean includeTargeted(TierContext context) {
        if (context == null || context.revoked() || context.suspended()) {
            return false;
        }
        return context.tier() == MemberTier.STANDARD_MEMBER
                || context.tier() == MemberTier.VERIFIED_COMMUNICANT;
    }

    public boolean includeCommunicant(TierContext context) {
        if (context == null || context.revoked() || context.suspended()) {
            return false;
        }
        return context.tier() == MemberTier.VERIFIED_COMMUNICANT;
    }
}
