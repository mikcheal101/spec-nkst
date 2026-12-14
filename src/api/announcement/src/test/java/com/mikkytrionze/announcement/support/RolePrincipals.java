package com.mikkytrionze.announcement.support;

import java.util.List;
import java.util.Locale;
import org.springframework.security.core.Authentication;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * T006 - canonical API test principals for the portal role matrix.
 * Authorized principals carry the canonical announcement permission
 * checked by PermissionEvaluatorService; plain members carry none.
 */
public final class RolePrincipals {

    private RolePrincipals() {
    }

    private static Authentication authentication(String name, String... authorities) {
        List<SimpleGrantedAuthority> granted = List.of(authorities).stream()
                .map(SimpleGrantedAuthority::new)
                .toList();
        return new UsernamePasswordAuthenticationToken(name, "n", granted);
    }

    /**
     * Plain baptised member with no portal permission.
     *
     * @return authentication without announcement permissions
     */
    public static Authentication plainBaptised() {
        return authentication("plain-baptised",
                "TIER_VERIFIED_COMMUNICANT", "ROLE_MEMBER");
    }

    /**
     * Plain non-baptised member with no portal permission.
     *
     * @return authentication without announcement permissions
     */
    public static Authentication plainNonBaptised() {
        return authentication("plain-non-baptised",
                "TIER_STANDARD_MEMBER", "ROLE_MEMBER");
    }

    /**
     * Elder principal with portal permission.
     *
     * @return authentication for the ELDER role
     */
    public static Authentication elder() {
        return authentication("elder",
                "TIER_VERIFIED_COMMUNICANT", "ROLE_MEMBER", "ROLE_ELDER",
                "ANNOUNCEMENTS:VIEW", "ANNOUNCEMENTS:READ");
    }

    /**
     * Admin principal with portal permission.
     *
     * @return authentication for the ADMIN role
     */
    public static Authentication admin() {
        return authentication("admin",
                "TIER_VERIFIED_COMMUNICANT", "ROLE_MEMBER", "ROLE_ADMIN",
                "ANNOUNCEMENTS:VIEW", "ANNOUNCEMENTS:READ");
    }

    /**
     * Super-admin principal with portal permission.
     *
     * @return authentication for the SUPER_ADMIN role
     */
    public static Authentication superAdmin() {
        return authentication("super-admin",
                "TIER_VERIFIED_COMMUNICANT", "ROLE_MEMBER", "ROLE_SUPER_ADMIN",
                "ANNOUNCEMENTS:VIEW", "ANNOUNCEMENTS:READ");
    }

    /**
     * Pastor principal with portal permission.
     *
     * @return authentication for the PASTOR role
     */
    public static Authentication pastor() {
        return authentication("pastor",
                "TIER_VERIFIED_COMMUNICANT", "ROLE_MEMBER", "ROLE_PASTOR",
                "ANNOUNCEMENTS:VIEW", "ANNOUNCEMENTS:READ");
    }

    /**
     * Deacon principal with portal permission.
     *
     * @return authentication for the DEACON role
     */
    public static Authentication deacon() {
        return authentication("deacon",
                "TIER_VERIFIED_COMMUNICANT", "ROLE_MEMBER", "ROLE_DEACON",
                "ANNOUNCEMENTS:VIEW", "ANNOUNCEMENTS:READ");
    }

    /**
     * Church-admin principal with portal permission.
     *
     * @return authentication for the CHURCH_ADMIN role
     */
    public static Authentication churchAdmin() {
        return authentication("church-admin",
                "TIER_VERIFIED_COMMUNICANT", "ROLE_MEMBER", "ROLE_CHURCH_ADMIN",
                "ANNOUNCEMENTS:VIEW", "ANNOUNCEMENTS:READ");
    }

    /**
     * Leadership-title principal with portal permission.
     *
     * @return authentication for an assigned leadership title
     */
    public static Authentication leadershipTitle() {
        return leadershipTitle("WORSHIP_LEADER");
    }

    /**
     * Leadership-title principal with portal permission for the given title.
     *
     * @param title assigned leadership title without the role prefix
     * @return authentication carrying the title authority
     */
    public static Authentication leadershipTitle(String title) {
        return authentication("title-" + title.toLowerCase(Locale.ROOT),
                "TIER_VERIFIED_COMMUNICANT", "ROLE_MEMBER", "ROLE_" + title,
                "LEADERSHIP_TITLE:" + title,
                "ANNOUNCEMENTS:VIEW", "ANNOUNCEMENTS:READ");
    }

    /**
     * Every authorized portal principal.
     *
     * @return list of authorized principals
     */
    public static List<Authentication> allAuthorized() {
        return List.of(elder(), admin(), superAdmin(), pastor(),
                deacon(), churchAdmin(), leadershipTitle());
    }

    /**
     * Every plain-member principal denied on the portal.
     *
     * @return list of plain-member principals
     */
    public static List<Authentication> plainMembers() {
        return List.of(plainBaptised(), plainNonBaptised());
    }
}
