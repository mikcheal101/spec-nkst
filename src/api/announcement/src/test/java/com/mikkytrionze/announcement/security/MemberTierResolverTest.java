package com.mikkytrionze.announcement.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * MemberTierResolver re-checks tier from the current request principal on
 * every call and keeps no cached state.
 */
class MemberTierResolverTest {

    private final MemberTierResolver resolver = new MemberTierResolver();

    private UsernamePasswordAuthenticationToken auth(String... authorities) {
        return new UsernamePasswordAuthenticationToken("user", "n",
                List.of(authorities).stream().map(SimpleGrantedAuthority::new).toList());
    }

    @Test
    void mapsTierAuthorities() {
        assertThat(resolver.resolve(auth("TIER_GUEST")).tier()).isEqualTo(MemberTier.GUEST);
        assertThat(resolver.resolve(auth("TIER_STANDARD_MEMBER")).tier())
                .isEqualTo(MemberTier.STANDARD_MEMBER);
        assertThat(resolver.resolve(auth("TIER_VERIFIED_COMMUNICANT")).tier())
                .isEqualTo(MemberTier.VERIFIED_COMMUNICANT);
    }

    @Test
    void unknownTierDefaultsToGuest() {
        TierContext context = resolver.resolve(auth("ANNOUNCEMENTS:VIEW"));

        assertThat(context.tier()).isEqualTo(MemberTier.GUEST);
        assertThat(context.revoked()).isFalse();
    }

    @Test
    void suspendedAndRevokedMarkersResolve() {
        assertThat(resolver.resolve(auth("TIER_STANDARD_MEMBER", "SUSPENDED")).suspended())
                .isTrue();
        assertThat(resolver.resolve(auth("TIER_STANDARD_MEMBER", "REVOKED")).revoked())
                .isTrue();
        assertThat(resolver.resolve(auth("TIER_REVOKED")).revoked()).isTrue();
    }

    @Test
    void nullAuthenticationDeniesClosed() {
        TierContext context = resolver.resolve(null);

        assertThat(context.revoked()).isTrue();
    }

    @Test
    void unauthenticatedTokenDeniesClosed() {
        TierContext context = resolver.resolve(
                new UsernamePasswordAuthenticationToken("user", "n"));

        assertThat(context.tier()).isEqualTo(MemberTier.GUEST);
        assertThat(context.revoked()).isTrue();
    }

    @Test
    void eachCallReEvaluatesThePrincipal() {
        assertThat(resolver.resolve(auth("TIER_GUEST")).tier()).isEqualTo(MemberTier.GUEST);
        assertThat(resolver.resolve(auth("TIER_VERIFIED_COMMUNICANT")).tier())
                .isEqualTo(MemberTier.VERIFIED_COMMUNICANT);
    }
}
