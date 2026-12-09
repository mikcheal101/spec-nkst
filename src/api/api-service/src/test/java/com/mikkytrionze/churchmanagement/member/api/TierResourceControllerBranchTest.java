package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.TierAccessGuard;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

/**
 * Branch coverage for {@link TierResourceController}: the kept user-scope
 * reads (contributions, announcements) enforce the uniform communicant
 * threshold from fresh server-side data, plus the fail-closed caller
 * resolution.
 */
@ExtendWith(MockitoExtension.class)
class TierResourceControllerBranchTest {

    @Mock private SecurityUtils securityUtils;
    @Mock private MemberRepository memberRepository;
    @Mock private TierAccessGuard tierAccessGuard;

    private TierResourceController controller() {
        return new TierResourceController(securityUtils, memberRepository, tierAccessGuard);
    }

    private Member caller(Long id, Long churchId) {
        Member actor = new Member();
        actor.setId(id);
        Member stored = new Member();
        stored.setId(id);
        if (churchId != null) {
            Church church = new Church();
            church.setId(churchId);
            stored.setChurch(church);
        }
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor);
        when(memberRepository.findById(id)).thenReturn(Optional.of(stored));
        return stored;
    }

    @Test
    void contributionRequiresCommunicantAccess() {
        // Verified grant returns exact 200 through the communicant check.
        caller(5L, 7L);

        var response = controller().contribution("offering-12");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("id", "offering-12");
        verify(tierAccessGuard).requireCommunicantAccess(5L, 7L);
    }

    @Test
    void announcementRequiresCommunicantAccess() {
        // Verified grant returns exact 200 through the communicant check.
        caller(5L, 7L);

        var response = controller().announcement("general-notice");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("id", "general-notice");
        verify(tierAccessGuard).requireCommunicantAccess(5L, 7L);
    }

    @Test
    void standardContributionDenied() {
        // Standard caller is below Verified: identical 403 on the contribution read.
        caller(5L, 7L);
        when(tierAccessGuard.requireCommunicantAccess(5L, 7L))
                .thenThrow(new TierDenialProblem());

        assertThatThrownBy(() -> controller().contribution("offering-12"))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void guestAnnouncementDenied() {
        // Guest caller is below Verified: identical 403 on the announcement read.
        caller(5L, 7L);
        when(tierAccessGuard.requireCommunicantAccess(5L, 7L))
                .thenThrow(new TierDenialProblem());

        assertThatThrownBy(() -> controller().announcement("general-notice"))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void suspendedAnnouncementDenied() {
        // Suspended reads as Guest-level: identical 403 on the announcement read.
        caller(5L, 7L);
        when(tierAccessGuard.requireCommunicantAccess(5L, 7L))
                .thenThrow(new TierDenialProblem());

        assertThatThrownBy(() -> controller().announcement("general-notice"))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void revokedDeniesBothReads() {
        // Revoked denies every resource: identical 403 on both endpoints.
        caller(5L, 7L);
        when(tierAccessGuard.requireCommunicantAccess(5L, 7L))
                .thenThrow(new TierDenialProblem());

        assertThatThrownBy(() -> controller().contribution("offering-12"))
                .isInstanceOf(TierDenialProblem.class);
        assertThatThrownBy(() -> controller().announcement("general-notice"))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void contributionIdIsNeverClassified() {
        // Id text never changes the uniform threshold on the contribution read.
        caller(5L, 7L);

        var response = controller().contribution("sunday-communicant-targeted-all");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("id", "sunday-communicant-targeted-all");
        verify(tierAccessGuard).requireCommunicantAccess(5L, 7L);
    }

    @Test
    void announcementIdIsNeverClassified() {
        // Id text never changes the uniform threshold on the announcement read.
        caller(5L, 7L);

        var response = controller().announcement("sunday-communicant-targeted-all");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("id", "sunday-communicant-targeted-all");
        verify(tierAccessGuard).requireCommunicantAccess(5L, 7L);
    }

    @Test
    void nonexistentIdDenialIsIdentical403() {
        // No resource lookup: a nonexistent id denies exactly like an insufficient tier.
        caller(5L, 7L);
        when(tierAccessGuard.requireCommunicantAccess(5L, 7L))
                .thenThrow(new TierDenialProblem());

        assertThatThrownBy(() -> controller().contribution("no-such-contribution"))
                .isInstanceOf(TierDenialProblem.class);
        assertThatThrownBy(() -> controller().announcement("no-such-announcement"))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void nullChurchPassesNullScope() {
        // Caller without a church still reaches the guard with a null scope (fail-closed downstream).
        caller(5L, null);

        controller().contribution("offering-12");

        verify(tierAccessGuard).requireCommunicantAccess(5L, null);
    }

    @Test
    void missingActorDenies() {
        // Unauthenticated caller denies on both endpoints.
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);

        assertThatThrownBy(() -> controller().contribution("offering-12"))
                .isInstanceOf(TierDenialProblem.class);
        assertThatThrownBy(() -> controller().announcement("general-notice"))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void actorWithoutIdDenies() {
        // Actor without an id denies before any guard check.
        Member actor = new Member();
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor);

        assertThatThrownBy(() -> controller().contribution("offering-12"))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void missingStoredMemberDenies() {
        // Caller missing from server-side data denies before any guard check.
        Member actor = new Member();
        actor.setId(5L);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor);
        when(memberRepository.findById(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> controller().announcement("general-notice"))
                .isInstanceOf(TierDenialProblem.class);
    }
}
