package com.mikkytrionze.churchmanagement.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Branch coverage for {@link TierScopeResolver}: server-derived scopes, the
 * tier-actor rule, audit actor facts, and bearer church-claim extraction.
 */
@ExtendWith(MockitoExtension.class)
class TierScopeResolverBranchTest {

    @Mock private SecurityUtils securityUtils;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private TierScopeResolver resolver() {
        return new TierScopeResolver(securityUtils);
    }

    private void authenticate(String name, List<String> authorities, Map<String, ?> details) {
        TestingAuthenticationToken token =
                new TestingAuthenticationToken(name, "pass", authorities.toArray(new String[0]));
        if (details != null) {
            token.setDetails(details);
        }
        SecurityContextHolder.getContext().setAuthentication(token);
    }

    private Member adminOf(Long churchId) {
        Member actor = new Member();
        actor.setId(2L);
        actor.setAdmin(true);
        Church church = new Church();
        church.setId(churchId);
        actor.setChurch(church);
        return actor;
    }

    @Test
    void visibleScopeUnionsClaimedChurch() {
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));
        authenticate("alice", List.of("ROLE_USER"), Map.of("churchId", 9L));

        assertThat(resolver().resolveVisibleChurchIds()).containsExactlyInAnyOrder(7L, 9L);
    }

    @Test
    void visibleScopeWithoutClaim() {
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));

        assertThat(resolver().resolveVisibleChurchIds()).containsExactly(7L);
    }

    @Test
    void churchInScopePasses() {
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));

        resolver().requireChurchInScope(7L);
    }

    @Test
    void nullChurchDenies() {
        assertThatThrownBy(() -> resolver().requireChurchInScope(null))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void outOfScopeChurchDenies() {
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));

        assertThatThrownBy(() -> resolver().requireChurchInScope(9L))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void nullChurchIsNeverAnActor() {
        assertThat(resolver().isTierActor(null)).isFalse();
        assertThatThrownBy(() -> resolver().requireTierActor(null))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void superAdminIsAnActor() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);

        assertThat(resolver().isTierActor(7L)).isTrue();
        resolver().requireTierActor(7L);
    }

    @Test
    void sameChurchAdminMemberIsAnActor() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(adminOf(7L));

        assertThat(resolver().isTierActor(7L)).isTrue();
    }

    @Test
    void otherChurchAdminMemberIsNotAnActor() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(adminOf(9L));

        assertThat(resolver().isTierActor(7L)).isFalse();
        assertThatThrownBy(() -> resolver().requireTierActor(7L))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void nonAdminWithoutScopeIsNotAnActor() {
        Member viewer = new Member();
        viewer.setId(2L);
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(viewer);

        assertThat(resolver().isTierActor(7L)).isFalse();
    }

    @Test
    void adminWithoutChurchRowIsNotAnActor() {
        Member churchless = new Member();
        churchless.setId(2L);
        churchless.setAdmin(true);
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(churchless);

        assertThat(resolver().isTierActor(7L)).isFalse();
    }

    @Test
    void missingActorIsNotAnActor() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);

        assertThat(resolver().isTierActor(7L)).isFalse();
    }

    @Test
    void clerkWithClaimedChurchIsAnActor() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        authenticate("clerk", List.of("CLERK"), Map.of("churchId", 7L));

        assertThat(resolver().isTierActor(7L)).isTrue();
    }

    @Test
    void churchAdminWithClaimedChurchIsAnActor() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        authenticate("admin", List.of("ROLE_CHURCH_ADMIN"), Map.of("churchId", 7L));

        assertThat(resolver().isTierActor(7L)).isTrue();
    }

    @Test
    void clerkWithDatabaseScopeIsAnActor() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        authenticate("clerk", List.of("CLERK"), Map.of("churchId", 9L));
        when(securityUtils.hasChurchScope(7L, true)).thenReturn(true);

        assertThat(resolver().isTierActor(7L)).isTrue();
    }

    @Test
    void clerkWithoutScopeIsNotAnActor() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        authenticate("clerk", List.of("CLERK"), Map.of("churchId", 9L));
        when(securityUtils.hasChurchScope(7L, true)).thenReturn(false);

        assertThat(resolver().isTierActor(7L)).isFalse();
    }

    @Test
    void nullAuthorityIsIgnored() {
        GrantedAuthority blank = mock(GrantedAuthority.class);
        when(blank.getAuthority()).thenReturn(null);
        TestingAuthenticationToken token =
                new TestingAuthenticationToken("clerk", "pass", List.of(blank, new SimpleGrantedAuthority("USER")));
        SecurityContextHolder.getContext().setAuthentication(token);
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);

        assertThat(resolver().isTierActor(7L)).isFalse();
    }

    @Test
    void claimedChurchFallsClosedWhenDetailsThrow() {
        org.springframework.security.core.Authentication broken =
                mock(org.springframework.security.core.Authentication.class);
        when(broken.getDetails()).thenThrow(new RuntimeException("store down"));
        SecurityContextHolder.getContext().setAuthentication(broken);

        assertThat(resolver().claimedChurchId()).isNull();
    }

    @Test
    void emptyAuthoritiesMapToUnknownRole() {
        authenticate("ghost", List.of(), Map.of("churchId", 7L));
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(null);

        TierScopeResolver.Actor actor = resolver().currentActor(7L);

        assertThat(actor.role()).isEqualTo("UNKNOWN");
    }

    @Test
    void nullAuthorityIsSkippedInRoleRanking() {
        GrantedAuthority blank = mock(GrantedAuthority.class);
        when(blank.getAuthority()).thenReturn(null);
        TestingAuthenticationToken token =
                new TestingAuthenticationToken("clerk", "pass", List.of(blank, new SimpleGrantedAuthority("CLERK")));
        SecurityContextHolder.getContext().setAuthentication(token);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(2L);

        TierScopeResolver.Actor actor = resolver().currentActor(7L);

        assertThat(actor.role()).isEqualTo("CLERK");
    }

    @Test
    void currentActorUsesUnknownWhenUnauthenticated() {
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(null);

        TierScopeResolver.Actor actor = resolver().currentActor(7L);

        assertThat(actor.username()).isEqualTo("unknown");
        assertThat(actor.scope()).isEqualTo("7");
    }

    @Test
    void currentActorEchoesPrincipal() {
        authenticate("alice", List.of("ROLE_USER", "CLERK"), null);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(2L);

        TierScopeResolver.Actor actor = resolver().currentActor(null);

        assertThat(actor.username()).isEqualTo("alice");
        assertThat(actor.userId()).isEqualTo(2L);
        assertThat(actor.role()).isEqualTo("CLERK");
        assertThat(actor.scope()).isNull();
    }

    @Test
    void actorRoleIsUnknownWithoutAuthentication() {
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(null);

        TierScopeResolver.Actor actor = resolver().currentActor(7L);

        assertThat(actor.role()).isEqualTo("UNKNOWN");
    }

    @Test
    void claimedChurchReadsNumericDetails() {
        authenticate("alice", List.of("ROLE_USER"), Map.of("churchId", 9L));

        assertThat(resolver().claimedChurchId()).isEqualTo(9L);
    }

    @Test
    void claimedChurchIgnoresNonMapDetails() {
        TestingAuthenticationToken token =
                new TestingAuthenticationToken("alice", "pass", "ROLE_USER");
        token.setDetails("not-a-map");
        SecurityContextHolder.getContext().setAuthentication(token);

        assertThat(resolver().claimedChurchId()).isNull();
    }

    @Test
    void claimedChurchIgnoresMissingAndNonNumericClaims() {
        authenticate("alice", List.of("ROLE_USER"), new HashMap<>());
        assertThat(resolver().claimedChurchId()).isNull();

        authenticate("alice", List.of("ROLE_USER"), Map.of("churchId", "seven"));
        assertThat(resolver().claimedChurchId()).isNull();

        assertThat(new TierScopeResolver(securityUtils).claimedChurchId()).isNull();
    }
}
