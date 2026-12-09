package com.mikkytrionze.churchmanagement.shared.security;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;

/**
 * Principal-scope derivation helper. Scope derives only from verified
 * server-side principal claims. Every client-supplied church ID is validated
 * against the authorized scope before any lookup. Cross-church use receives
 * the identical denial.
 */
@Component
@RequiredArgsConstructor
public class TierScopeResolver {

    private final SecurityUtils securityUtils;

    /** Server-derived visible church IDs. Scope derives only from server-side
     * database scopes; token claims never grant scope. */
    public Set<Long> resolveVisibleChurchIds() {
        return new java.util.HashSet<>(securityUtils.getScopedChurchIds());
    }

    /** Validates one client-supplied church ID against the server scope. */
    public void requireChurchInScope(Long churchId) {
        if (churchId == null || !resolveVisibleChurchIds().contains(churchId)) {
            throw new TierDenialProblem();
        }
    }

    /**
     * Tier actor rule: a super admin, or a church admin or clerk authority
     * with database scope for the church, or an admin member row of the same church.
     * Database scopes alone decide; token claims never grant actor status.
     * Fail-closed otherwise.
     */
    public void requireTierActor(Long churchId) {
        if (!isTierActor(churchId)) {
            throw new TierDenialProblem();
        }
    }

    /** Same rule as {@link #requireTierActor} without throwing. */
    public boolean isTierActor(Long churchId) {
        if (churchId == null) {
            return false;
        }
        if (securityUtils.isSuperAdmin()) {
            return true;
        }
        if (!hasAdminOrClerkAuthority()) {
            return isSameChurchAdminMember(churchId);
        }
        return securityUtils.hasChurchScope(churchId, true);
    }

    private boolean isSameChurchAdminMember(Long churchId) {
        Member actor = securityUtils.getCurrentMemberOrNull();
        return actor != null && actor.isAdmin()
                && actor.getChurch() != null
                && churchId.equals(actor.getChurch().getId());
    }

    /** Actor facts for audit rows: id, name, role, and church scope. */
    public Actor currentActor(Long churchId) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        String username = authentication == null ? "unknown" : authentication.getName();
        Long userId = securityUtils.getCurrentUserIdOrNull();
        return new Actor(userId, username, actorRole(), churchId == null ? null : String.valueOf(churchId));
    }

    private boolean hasAdminOrClerkAuthority() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .map(authority -> authority.getAuthority())
                .filter(authority -> authority != null)
                .map(authority -> authority.toUpperCase(Locale.ROOT))
                .anyMatch(authority -> authority.contains("CHURCH_ADMIN")
                        || authority.contains("CLERK"));
    }

    private String actorRole() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            return "UNKNOWN";
        }
        return authentication.getAuthorities().stream()
                .map(authority -> authority.getAuthority())
                .filter(authority -> authority != null)
                .sorted()
                .findFirst()
                .orElse("UNKNOWN");
    }

    /** Server-resolved actor identity for tier audit rows. */
    public record Actor(Long userId, String username, String role, String scope) {
    }
}
