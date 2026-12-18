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

    private static final String ROLE_MEMBER = "ROLE_MEMBER";
    private static final String ROLE_SUPER_ADMIN = "ROLE_SUPER_ADMIN";
    private static final String SUPER_ADMIN = "SUPER_ADMIN";
    private static final Set<String> MEMBER_ROLES = Set.of(
            ROLE_MEMBER, "ROLE_MEMBER_BAPTISED", "ROLE_MEMBER_UNBAPTISED");

    public boolean has(Authentication authentication, String resource, String action) {
        if (authentication == null) {
            return false;
        }
        Set<String> auths = authorities(authentication);
        if (grants(auths, resource, action)) {
            return !isMemberShaped(auths) || grants(auths, resource, "READ");
        }
        return isPlatformSuperAdmin(auths) && !isMemberShaped(auths);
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
        return authorities(authentication).stream()
                .map(authority -> authority.toUpperCase(Locale.ROOT))
                .anyMatch(MEMBER_ROLES::contains);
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
        return auths.stream()
                .map(authority -> authority.toUpperCase(Locale.ROOT))
                .anyMatch(MEMBER_ROLES::contains);
    }

    private static boolean isPlatformSuperAdmin(Set<String> auths) {
        return auths.contains(ROLE_SUPER_ADMIN) || auths.contains(SUPER_ADMIN);
    }
}
