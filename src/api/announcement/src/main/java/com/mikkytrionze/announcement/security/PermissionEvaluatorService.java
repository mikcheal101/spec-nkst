package com.mikkytrionze.announcement.security;

import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

@Component("perm")
public class PermissionEvaluatorService {

    public boolean has(Authentication authentication, String resource, String action) {
        if (authentication == null || resource == null || action == null) {
            return false;
        }
        Set<String> auths = authorities(authentication);
        Set<String> canonical = PrincipalAuthorities.canonicalAuthorities(authentication);
        if (grants(auths, resource, action)) {
            return !isMemberShaped(canonical) || grants(auths, resource, "READ");
        }
        return isPlatformSuperAdmin(canonical);
    }

    /**
     * True when the principal is a member account. Members hold no portal
     * permission grants by default, so the member-facing announcement read
     * gates on this identity instead of a permission they never receive.
     * Scope, tier, audience, and per-item role checks stay in the service.
     */
    public boolean isMember(Authentication authentication) {
        if (authentication == null) {
            return false;
        }
        return isMemberShaped(PrincipalAuthorities.canonicalAuthorities(authentication));
    }

    private static Set<String> authorities(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    private static boolean grants(Set<String> auths, String resource, String action) {
        if (resource == null || action == null) {
            return false;
        }
        String canonical = (resource + ":" + action).toUpperCase(Locale.ROOT);
        String legacy = ("CAN_" + action + "_" + resource).toUpperCase(Locale.ROOT);
        return auths.contains(canonical)
                || auths.contains(legacy)
                || auths.contains(legacy.toLowerCase(Locale.ROOT));
    }

    private static boolean isMemberShaped(Set<String> auths) {
        return PrincipalAuthorities.isMemberShaped(auths);
    }

    /** Accepts ROLE_SUPER_ADMIN and the bare SUPER_ADMIN grant, never a member. */
    private static boolean isPlatformSuperAdmin(Set<String> auths) {
        return PrincipalAuthorities.isSuperAdmin(auths);
    }
}
