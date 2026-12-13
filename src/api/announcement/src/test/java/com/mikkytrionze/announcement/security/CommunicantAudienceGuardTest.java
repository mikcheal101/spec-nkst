package com.mikkytrionze.announcement.security;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mikkytrionze.announcement.domain.model.Announcement;
import com.mikkytrionze.announcement.domain.model.Audience;
import com.mikkytrionze.announcement.domain.model.Priority;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * T044 - CommunicantAudienceGuard re-checks tier per request and opens
 * communicant-only items only for Verified Communicants.
 */
class CommunicantAudienceGuardTest {

    private CommunicantAudienceGuard guard;

    @BeforeEach
    void setUp() {
        MemberTierResolver resolver = new MemberTierResolver();
        guard = new CommunicantAudienceGuard(resolver, new TierAudienceFilter());
    }

    private Authentication auth(String... authorities) {
        return new UsernamePasswordAuthenticationToken("user", "n",
                List.of(authorities).stream().map(SimpleGrantedAuthority::new).toList());
    }

    private Announcement item(Audience audience) {
        return Announcement.builder()
                .id(1L)
                .churchId(1L)
                .churchName("C1")
                .title("T")
                .content("c")
                .priority(Priority.HIGH)
                .rolesAllowed(List.of("MEMBER"))
                .expiresAt(LocalDateTime.now().plusDays(1))
                .audience(audience)
                .eligibleStandard(true)
                .deleted(false)
                .build();
    }

    @Test
    void verifiedCommunicantPasses() {
        assertThatCode(() -> guard.requireVisible(
                item(Audience.COMMUNICANT_ONLY), auth("TIER_VERIFIED_COMMUNICANT", "ROLE_MEMBER")))
                .doesNotThrowAnyException();
    }

    @Test
    void standardMemberIsDenied() {
        assertThatThrownBy(() -> guard.requireVisible(
                item(Audience.COMMUNICANT_ONLY), auth("TIER_STANDARD_MEMBER", "ROLE_MEMBER")))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Access denied");
    }

    @Test
    void guestIsDenied() {
        assertThatThrownBy(() -> guard.requireVisible(
                item(Audience.COMMUNICANT_ONLY), auth("TIER_GUEST", "ROLE_MEMBER")))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Access denied");
    }

    @Test
    void suspendedVerifiedIsDenied() {
        assertThatThrownBy(() -> guard.requireVisible(item(Audience.COMMUNICANT_ONLY),
                auth("TIER_VERIFIED_COMMUNICANT", "SUSPENDED", "ROLE_MEMBER")))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Access denied");
    }

    @Test
    void nullItemDeniesClosed() {
        assertThatThrownBy(() -> guard.requireVisible(null, auth("TIER_VERIFIED_COMMUNICANT", "ROLE_MEMBER")))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Access denied");
    }

    @Test
    void roleMismatchDeniesClosed() {
        assertThatThrownBy(() -> guard.requireVisible(
                item(Audience.ALL), auth("TIER_STANDARD_MEMBER", "ROLE_OTHER")))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Access denied");
    }
}
