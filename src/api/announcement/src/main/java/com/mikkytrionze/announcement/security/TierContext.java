package com.mikkytrionze.announcement.security;

/**
 * Tier snapshot resolved fresh from the request principal.
 */
public record TierContext(MemberTier tier, boolean suspended, boolean revoked) {

    public TierContext {
        if (tier == null) {
            tier = MemberTier.GUEST;
        }
    }
}
