package com.mikkytrionze.announcement.security;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

/**
 * One canonical view of a caller's authorities for every security decision in
 * the module.
 *
 * <p>Authority strings arrive in mixed shapes ({@code ROLE_MEMBER},
 * {@code member}, {@code ROLE_ADMIN}), so each value is stripped, upper-cased,
 * and freed of at most one leading {@code ROLE_} prefix before it is compared.
 * Nested prefixes are preserved on purpose: permission keys are added verbatim
 * as authorities, so collapsing {@code ROLE_ROLE_SUPER_ADMIN} would promote a
 * doubly-prefixed grant to the platform super admin. Keeping the
 * canonicalization here means the member and super-admin predicates cannot
 * drift apart between the scope, permission, and audience checks.
 */
public final class PrincipalAuthorities {

    private static final String ROLE_PREFIX = "ROLE_";

    private PrincipalAuthorities() {
    }

    /**
     * Canonical form: stripped, upper-cased, with at most one leading ROLE_
     * prefix removed. A nested prefix is data, not decoration, and is kept.
     */
    public static String canonical(String authority) {
        if (authority == null) {
            return "";
        }
        String upper = authority.strip().toUpperCase(Locale.ROOT);
        if (upper.startsWith(ROLE_PREFIX)) {
            return upper.substring(ROLE_PREFIX.length());
        }
        return upper;
    }

    /** Canonical authority set; empty for an absent authentication. */
    public static Set<String> canonicalAuthorities(Authentication auth) {
        if (auth == null) {
            return Set.of();
        }
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .map(PrincipalAuthorities::canonical)
                .collect(Collectors.toSet());
    }

    /** True for any member-shaped principal, baptised or not. */
    public static boolean isMemberShaped(Set<String> authorities) {
        return authorities.contains("MEMBER")
                || authorities.contains("MEMBER_BAPTISED")
                || authorities.contains("MEMBER_UNBAPTISED");
    }

    /**
     * True only for a platform super admin. A member-shaped principal is never
     * one, even when it also carries the super-admin grant.
     */
    public static boolean isSuperAdmin(Set<String> authorities) {
        return authorities.contains("SUPER_ADMIN") && !isMemberShaped(authorities);
    }
}
