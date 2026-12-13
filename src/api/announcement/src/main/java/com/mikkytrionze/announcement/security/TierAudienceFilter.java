package com.mikkytrionze.announcement.security;

import com.mikkytrionze.announcement.domain.model.Announcement;
import com.mikkytrionze.announcement.domain.model.Audience;
import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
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

    public boolean hasRoleAccess(Announcement item, Authentication auth) {
        if (item == null || item.getRolesAllowed() == null) {
            return true;
        }
        if (item.getRolesAllowed().isEmpty()) {
            return true;
        }
        if (auth == null) {
            return false;
        }
        Set<String> caller = auth.getAuthorities().stream()
                .map(a -> canonical(a.getAuthority()))
                .collect(Collectors.toSet());
        if (caller.contains("SUPER_ADMIN")) {
            return true;
        }
        return item.getRolesAllowed().stream()
                .map(TierAudienceFilter::canonical)
                .anyMatch(caller::contains);
    }

    static String canonical(String role) {
        if (role == null) {
            return "";
        }
        String upper = role.trim().toUpperCase(Locale.ROOT);
        return upper.startsWith("ROLE_") ? upper.substring(5) : upper;
    }

    public boolean isVisible(Announcement item, TierContext context, Authentication auth) {
        return isVisible(item, context) && hasRoleAccess(item, auth);
    }

    public Collection<Announcement> filterByRole(Collection<Announcement> items, Authentication auth) {
        if (items == null) {
            return java.util.List.of();
        }
        return items.stream().filter(a -> hasRoleAccess(a, auth)).toList();
    }
}
