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
        return auths.contains(ROLE_MEMBER);
    }

    private static boolean isPlatformSuperAdmin(Set<String> auths) {
        return auths.contains(ROLE_SUPER_ADMIN) || auths.contains(SUPER_ADMIN);
    }
}
