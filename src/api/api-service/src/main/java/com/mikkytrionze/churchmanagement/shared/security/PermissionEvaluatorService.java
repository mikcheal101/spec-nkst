package com.mikkytrionze.churchmanagement.shared.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Component("perm")
public class PermissionEvaluatorService {

    private static final Set<String> CHURCH_ADMIN_ACTIONS = Set.of("VIEW", "READ", "UPDATE", "CREATE");

    public boolean has(Authentication authentication, String resource, String action) {
        if (authentication == null) return false;
        Set<String> auths = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority).filter(a -> a != null).collect(Collectors.toSet());
        String canonical = (resource + ":" + action).toUpperCase(Locale.ROOT);
        String legacy = ("CAN_" + action + "_" + resource).toUpperCase(Locale.ROOT);
        String legacyLower = legacy.toLowerCase(Locale.ROOT);
        if (auths.contains(canonical) || auths.contains(legacy) || auths.contains(legacyLower)
                || auths.contains(AuthorityRoles.ROLE_SUPER_ADMIN) || auths.contains(AuthorityRoles.SUPER_ADMIN)) {
            return true;
        }
        // A church admin is a scoped role, not a global permission grant. The controller
        // gates below only decide whether the request may reach the service; SecurityUtils
        // still enforces per-church scope there. DELETE intentionally stays super-admin-only.
        boolean churchAdmin = auths.contains(AuthorityRoles.ROLE_CHURCH_ADMIN) || auths.contains(AuthorityRoles.CHURCH_ADMIN);
        return churchAdmin && "CHURCH".equalsIgnoreCase(resource)
                && action != null && CHURCH_ADMIN_ACTIONS.contains(action.toUpperCase(Locale.ROOT));
    }
}
