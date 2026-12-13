package com.mikkytrionze.announcement.security;

import com.mikkytrionze.announcement.domain.model.Announcement;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Per-request guard for audience-restricted reads. The guard resolves tier
 * from the current principal on each call and denies closed on any mismatch.
 * The denial body stays identical for every tier.
 */
@Component
@RequiredArgsConstructor
public class CommunicantAudienceGuard {

    private final MemberTierResolver tierResolver;
    private final TierAudienceFilter audienceFilter;

    public void requireVisible(Announcement announcement, Authentication authentication) {
        TierContext context = tierResolver.resolve(authentication);
        if (!audienceFilter.isVisible(announcement, context)) {
            throw new AccessDeniedException("Access denied");
        }
        if (!audienceFilter.hasRoleAccess(announcement, authentication)) {
            throw new AccessDeniedException("Access denied");
        }
    }
}
