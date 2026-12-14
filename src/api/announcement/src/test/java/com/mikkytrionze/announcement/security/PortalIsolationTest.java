package com.mikkytrionze.announcement.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.mikkytrionze.announcement.support.RolePrincipals;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * Portal isolation regression: a principal scoped to one church is denied
 * another church, and a self-asserted portal grant confers no access until
 * the server verifies the role against the authoritative scope.
 */
@ExtendWith(MockitoExtension.class)
class PortalIsolationTest {

    private static final Long CHURCH_A = 1L;
    private static final Long CHURCH_B = 2L;

    @Mock
    private ObjectProvider<JdbcTemplate> jdbcProvider;

    @Mock
    private ObjectProvider<ScopeClient> scopeClientProvider;

    @Mock
    private ScopeClient scopeClient;

    private final PermissionEvaluatorService perm = new PermissionEvaluatorService();

    private ScopeService scopesFor(Long... churchIds) {
        when(jdbcProvider.getIfAvailable()).thenReturn(null);
        when(scopeClientProvider.getIfAvailable()).thenReturn(scopeClient);
        when(scopeClient.scopedChurchIds()).thenReturn(List.of(churchIds));
        return new ScopeService(jdbcProvider, scopeClientProvider);
    }

    private static Authentication forgedPortalClaim() {
        List<SimpleGrantedAuthority> granted = List.of(
                new SimpleGrantedAuthority("TIER_VERIFIED_COMMUNICANT"),
                new SimpleGrantedAuthority("ROLE_MEMBER"),
                new SimpleGrantedAuthority("ROLE_ELDER"),
                new SimpleGrantedAuthority("ANNOUNCEMENTS:VIEW"));
        return new UsernamePasswordAuthenticationToken("plain-baptised", "n", granted);
    }

    private static Authentication forgedSuperAdmin() {
        List<SimpleGrantedAuthority> granted = List.of(
                new SimpleGrantedAuthority("TIER_VERIFIED_COMMUNICANT"),
                new SimpleGrantedAuthority("ROLE_MEMBER"),
                new SimpleGrantedAuthority("ROLE_SUPER_ADMIN"));
        return new UsernamePasswordAuthenticationToken("plain-baptised", "n", granted);
    }

    @Test
    void plainMemberOfChurchACannotReadChurchB() {
        ScopeService scopes = scopesFor(CHURCH_A);
        Authentication member = RolePrincipals.plainBaptised();

        assertThat(scopes.scopedChurchIds(member)).containsExactly(CHURCH_A);
        assertThat(scopes.canAccessChurch(member, CHURCH_B)).isFalse();
    }

    @Test
    void elderKeepsOwnChurchAccessButDeniedElsewhere() {
        ScopeService scopes = scopesFor(CHURCH_A);
        Authentication elder = RolePrincipals.elder();

        assertThat(perm.has(elder, "ANNOUNCEMENTS", "VIEW")).isTrue();
        assertThat(scopes.canAccessChurch(elder, CHURCH_A)).isTrue();
        assertThat(scopes.canAccessChurch(elder, CHURCH_B)).isFalse();
        assertThat(scopes.canAccessChurch(elder, null)).isFalse();
    }

    @Test
    void selfGrantedPortalClaimMustNotConferAccess() {
        ScopeService scopes = scopesFor();
        Authentication forged = forgedPortalClaim();

        assertThat(scopes.scopedChurchIds(forged)).isEmpty();
        assertThat(perm.has(forged, "ANNOUNCEMENTS", "VIEW")).isFalse();
    }

    @Test
    void selfClaimedSuperAdminMustNotOpenOtherChurches() {
        ScopeService scopes = scopesFor(CHURCH_A);
        Authentication forged = forgedSuperAdmin();

        assertThat(scopes.scopedChurchIds(forged)).containsExactly(CHURCH_A);
        assertThat(perm.has(forged, "ANNOUNCEMENTS", "VIEW")).isFalse();
    }
}
