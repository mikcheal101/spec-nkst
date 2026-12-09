package com.mikkytrionze.churchmanagement.member.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import com.mikkytrionze.churchmanagement.shared.security.MemberTierGuard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Branch coverage for {@link TierAccessGuard}: the Guest floor, the
 * eligibility flag for Standard Members, and the communicant-only edge.
 */
@ExtendWith(MockitoExtension.class)
class TierAccessGuardBranchTest {

    @Mock private MemberTierGuard tierGuard;

    private TierAccessGuard guard() {
        return new TierAccessGuard(tierGuard);
    }

    @Test
    void guestAccessDelegates() {
        when(tierGuard.requireMinimum(1L, 7L, MemberTier.GUEST)).thenReturn(MemberTier.GUEST);

        assertThat(guard().requireGuestAccess(1L, 7L)).isEqualTo(MemberTier.GUEST);
    }

    @Test
    void standardAccessPassesEligibleMember() {
        when(tierGuard.requireMinimum(1L, 7L, MemberTier.GUEST)).thenReturn(MemberTier.STANDARD_MEMBER);

        assertThat(guard().requireStandardAccess(1L, 7L, true)).isEqualTo(MemberTier.STANDARD_MEMBER);
    }

    @Test
    void standardAccessDeniesGuest() {
        when(tierGuard.requireMinimum(1L, 7L, MemberTier.GUEST)).thenReturn(MemberTier.GUEST);

        assertThatThrownBy(() -> guard().requireStandardAccess(1L, 7L, true))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void standardAccessDeniesIneligibleMember() {
        when(tierGuard.requireMinimum(1L, 7L, MemberTier.GUEST)).thenReturn(MemberTier.STANDARD_MEMBER);

        assertThatThrownBy(() -> guard().requireStandardAccess(1L, 7L, false))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void standardAccessPassesCommunicantWithoutEligibility() {
        when(tierGuard.requireMinimum(1L, 7L, MemberTier.GUEST)).thenReturn(MemberTier.VERIFIED_COMMUNICANT);

        assertThat(guard().requireStandardAccess(1L, 7L, false))
                .isEqualTo(MemberTier.VERIFIED_COMMUNICANT);
    }

    @Test
    void communicantAccessDelegates() {
        when(tierGuard.requireMinimum(1L, 7L, MemberTier.VERIFIED_COMMUNICANT))
                .thenReturn(MemberTier.VERIFIED_COMMUNICANT);

        assertThat(guard().requireCommunicantAccess(1L, 7L)).isEqualTo(MemberTier.VERIFIED_COMMUNICANT);
    }
}
