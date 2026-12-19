package com.mikkytrionze.announcement.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * Member read gate plus the unchanged portal permission semantics: a member
 * principal passes {@code isMember} without a portal grant, and {@code has}
 * keeps its existing grant and member-shaped rules.
 */
class PermissionEvaluatorServiceTest {

    private final PermissionEvaluatorService perm = new PermissionEvaluatorService();

    private static Authentication auth(String... authorities) {
        return new UsernamePasswordAuthenticationToken("principal", "n",
                List.of(authorities).stream().map(SimpleGrantedAuthority::new).toList());
    }

    @Test
    void memberRolesAreRecognisedAsMemberPrincipals() {
        assertThat(perm.isMember(auth("ROLE_MEMBER_UNBAPTISED"))).isTrue();
        assertThat(perm.isMember(auth("ROLE_MEMBER_BAPTISED"))).isTrue();
        assertThat(perm.isMember(auth("ROLE_MEMBER"))).isTrue();
        assertThat(perm.isMember(auth("role_member_baptised"))).isTrue();
    }

    @Test
    void nonMembersAndAnonymousAreNotMemberPrincipals() {
        assertThat(perm.isMember(auth("ROLE_ELDER"))).isFalse();
        assertThat(perm.isMember(auth("ROLE_SUPER_ADMIN"))).isFalse();
        assertThat(perm.isMember(null)).isFalse();
    }

    @Test
    void nullResourceOrActionNeverGrants() {
        assertThat(perm.has(auth("ROLE_ADMIN", "ANNOUNCEMENTS:VIEW"), null, "VIEW")).isFalse();
        assertThat(perm.has(auth("ROLE_ADMIN", "ANNOUNCEMENTS:VIEW"), "ANNOUNCEMENTS", null))
                .isFalse();
        assertThat(perm.has(auth("ROLE_SUPER_ADMIN"), null, "VIEW")).isFalse();
        assertThat(perm.has(auth("SUPER_ADMIN"), "ANNOUNCEMENTS", null)).isFalse();
    }

    @Test
    void memberWithoutGrantStillFailsThePortalPermissionCheck() {
        assertThat(perm.has(auth("ROLE_MEMBER_UNBAPTISED"), "ANNOUNCEMENTS", "VIEW")).isFalse();
    }

    @Test
    void memberViewGrantIsDeniedByThePortalCheckButPassesTheMemberGate() {
        Authentication member = auth("ROLE_MEMBER_UNBAPTISED", "ANNOUNCEMENTS:VIEW");

        assertThat(perm.has(member, "ANNOUNCEMENTS", "VIEW")).isFalse();
        assertThat(perm.isMember(member)).isTrue();
    }

    @Test
    void grantedNonMemberKeepsPortalAccessAndAnonymousIsDenied() {
        assertThat(perm.has(auth("ROLE_ELDER", "ANNOUNCEMENTS:VIEW"), "ANNOUNCEMENTS", "VIEW")).isTrue();
        assertThat(perm.has(null, "ANNOUNCEMENTS", "VIEW")).isFalse();
    }
}
