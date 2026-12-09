package com.mikkytrionze.announcement.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * Resolves the caller tier from the current request principal on every call.
 * The resolver keeps no cache, so each protected request re-checks tier
 * with zero staleness. Unknown tiers fail closed to GUEST.
 */
@Service
public class MemberTierResolver {

    static final String TIER_PREFIX = "TIER_";
    static final String SUSPENDED = "SUSPENDED";
    static final String REVOKED = "REVOKED";
    static final String TIER_REVOKED = "TIER_REVOKED";

    public TierContext resolve(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return new TierContext(MemberTier.GUEST, false, true);
        }
        Set<String> authorities = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
        boolean revoked = authorities.contains(REVOKED) || authorities.contains(TIER_REVOKED);
        boolean suspended = authorities.contains(SUSPENDED);
        return new TierContext(resolveTier(authorities), suspended, revoked);
    }

    private MemberTier resolveTier(Set<String> authorities) {
        if (authorities.contains(TIER_PREFIX + MemberTier.VERIFIED_COMMUNICANT.name())) {
            return MemberTier.VERIFIED_COMMUNICANT;
        }
        if (authorities.contains(TIER_PREFIX + MemberTier.STANDARD_MEMBER.name())) {
            return MemberTier.STANDARD_MEMBER;
        }
        return MemberTier.GUEST;
    }
}
