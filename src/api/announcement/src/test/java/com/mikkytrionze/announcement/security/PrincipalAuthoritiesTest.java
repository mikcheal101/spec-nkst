package com.mikkytrionze.announcement.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * The shared canonicalization contract: every authority shape resolves to one
 * form, and a member-shaped principal is never a platform super admin.
 */
class PrincipalAuthoritiesTest {

    private static Authentication auth(String... authorities) {
        return new UsernamePasswordAuthenticationToken("caller", "n",
                java.util.Arrays.stream(authorities).map(SimpleGrantedAuthority::new).toList());
    }

    @Test
    void canonicalStripsEveryLeadingRolePrefix() {
        assertThat(PrincipalAuthorities.canonical(null)).isEmpty();
        assertThat(PrincipalAuthorities.canonical("   ")).isEmpty();
        assertThat(PrincipalAuthorities.canonical(" role_admin ")).isEqualTo("ADMIN");
        assertThat(PrincipalAuthorities.canonical("ROLE_ROLE_SUPER_ADMIN")).isEqualTo("SUPER_ADMIN");
        assertThat(PrincipalAuthorities.canonical("MEMBER")).isEqualTo("MEMBER");
    }

    @Test
    void canonicalAuthoritiesIsEmptyOnlyForAnAbsentAuthentication() {
        assertThat(PrincipalAuthorities.canonicalAuthorities(null)).isEmpty();
        assertThat(PrincipalAuthorities.canonicalAuthorities(auth("ROLE_MEMBER", "role_admin")))
                .containsExactlyInAnyOrder("MEMBER", "ADMIN");
    }

    @Test
    void memberShapedPrincipalsAreNeverSuperAdmins() {
        assertThat(PrincipalAuthorities.isMemberShaped(Set.of("MEMBER"))).isTrue();
        assertThat(PrincipalAuthorities.isMemberShaped(Set.of("MEMBER_BAPTISED"))).isTrue();
        assertThat(PrincipalAuthorities.isMemberShaped(Set.of("MEMBER_UNBAPTISED"))).isTrue();
        assertThat(PrincipalAuthorities.isMemberShaped(Set.of("ADMIN"))).isFalse();

        assertThat(PrincipalAuthorities.isSuperAdmin(Set.of("SUPER_ADMIN"))).isTrue();
        assertThat(PrincipalAuthorities.isSuperAdmin(Set.of("SUPER_ADMIN", "MEMBER"))).isFalse();
        assertThat(PrincipalAuthorities.isSuperAdmin(Set.of("ADMIN"))).isFalse();
    }
}
