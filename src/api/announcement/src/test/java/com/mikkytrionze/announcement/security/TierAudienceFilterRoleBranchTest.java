package com.mikkytrionze.announcement.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.mikkytrionze.announcement.domain.model.Announcement;
import com.mikkytrionze.announcement.domain.model.Audience;
import com.mikkytrionze.announcement.domain.model.Priority;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * T199 - role access: open rows, empty role lists, missing auth, super-admin
 * bypass, canonical prefixes, and the null collection guard.
 */
class TierAudienceFilterRoleBranchTest {

    private final TierAudienceFilter filter = new TierAudienceFilter();

    private static Authentication auth(String... authorities) {
        return new UsernamePasswordAuthenticationToken("caller", "n",
                java.util.Arrays.stream(authorities).map(SimpleGrantedAuthority::new).toList());
    }

    private static Announcement item(List<String> roles) {
        return Announcement.builder()
                .id(1L).churchId(1L).churchName("C").title("t").content("c")
                .priority(Priority.LOW).rolesAllowed(roles)
                .expiresAt(LocalDateTime.of(2026, 12, 31, 10, 0))
                .audience(Audience.ALL).eligibleStandard(false).deleted(false)
                .build();
    }

    @Test
    void absentItemOrRoleListIsOpen() {
        assertThat(filter.hasRoleAccess(null, auth("ROLE_MEMBER"))).isTrue();
        assertThat(filter.hasRoleAccess(item(null), auth("ROLE_MEMBER"))).isTrue();
        assertThat(filter.hasRoleAccess(item(List.of()), null)).isTrue();
    }

    @Test
    void restrictedRowWithNoAuthenticationIsClosed() {
        assertThat(filter.hasRoleAccess(item(List.of("DEACON")), null)).isFalse();
    }

    @Test
    void superAdminAndMatchingCanonicalRolesOpen() {
        Announcement restricted = item(List.of("ROLE_DEACON"));

        assertThat(filter.hasRoleAccess(restricted, auth("SUPER_ADMIN"))).isTrue();
        assertThat(filter.hasRoleAccess(restricted, auth("ROLE_DEACON"))).isTrue();
        assertThat(filter.hasRoleAccess(restricted, auth("deacon"))).isTrue();
        assertThat(filter.hasRoleAccess(restricted, auth("MEMBER"))).isFalse();
    }

    @Test
    void memberShapedSuperAdminDoesNotBypassRoleTargeting() {
        Announcement adminOnly = item(List.of("ADMIN"));

        assertThat(filter.hasRoleAccess(adminOnly, auth("ROLE_SUPER_ADMIN"))).isTrue();
        assertThat(filter.hasRoleAccess(adminOnly,
                auth("ROLE_SUPER_ADMIN", "ROLE_MEMBER"))).isFalse();
    }

    @Test
    void canonicalHandlesNullAndNonPrefixedValues() {
        assertThat(TierAudienceFilter.canonical(null)).isEmpty();
        assertThat(TierAudienceFilter.canonical(" role_admin ")).isEqualTo("ADMIN");
        assertThat(TierAudienceFilter.canonical("MEMBER")).isEqualTo("MEMBER");
    }

    @Test
    void filterByRoleHandlesNullAndFiltersRestrictedRows() {
        Announcement open = item(null);
        Announcement restricted = item(List.of("DEACON"));

        assertThat(filter.filterByRole(null, auth("MEMBER"))).isEmpty();
        assertThat(filter.filterByRole(List.of(open, restricted), auth("MEMBER")))
                .containsExactly(open);
    }
}
