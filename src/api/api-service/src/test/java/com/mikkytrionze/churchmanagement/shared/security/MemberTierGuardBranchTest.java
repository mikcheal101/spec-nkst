package com.mikkytrionze.churchmanagement.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Branch coverage for {@link MemberTierGuard}: revoked/suspended/null tiers,
 * the minimum-tier comparison, and the in-scope load guards.
 */
@ExtendWith(MockitoExtension.class)
class MemberTierGuardBranchTest {

    @Mock private MemberRepository memberRepository;

    private MemberTierGuard guard() {
        return new MemberTierGuard(memberRepository);
    }

    private Member member(MemberTier tier) {
        Member member = new Member();
        member.setId(5L);
        member.setTier(tier);
        member.setChurch(church(7L));
        return member;
    }

    private Church church(Long id) {
        Church church = new Church();
        church.setId(id);
        return church;
    }

    @Test
    void nullMemberDenies() {
        assertThatThrownBy(() -> guard().effectiveTier((Member) null))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void revokedMemberDenies() {
        Member member = member(MemberTier.GUEST);
        member.setRevoked(true);

        assertThatThrownBy(() -> guard().effectiveTier(member))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void suspendedMemberReadsAsGuest() {
        Member member = member(MemberTier.VERIFIED_COMMUNICANT);
        member.setSuspended(true);

        assertThat(guard().effectiveTier(member)).isEqualTo(MemberTier.GUEST);
    }

    @Test
    void nullTierReadsAsGuest() {
        Member member = member(null);

        assertThat(guard().effectiveTier(member)).isEqualTo(MemberTier.GUEST);
    }

    @Test
    void storedTierIsReturned() {
        assertThat(guard().effectiveTier(member(MemberTier.STANDARD_MEMBER)))
                .isEqualTo(MemberTier.STANDARD_MEMBER);
    }

    @Test
    void belowMinimumDenies() {
        stubScope(member(MemberTier.GUEST));

        assertThatThrownBy(() -> guard().requireMinimum(5L, 7L, MemberTier.STANDARD_MEMBER))
                .isInstanceOf(TierDenialProblem.class);
    }

    private void stubScope(Member member) {
        when(memberRepository.findById(5L)).thenReturn(Optional.ofNullable(member));
    }

    @Test
    void atMinimumPasses() {
        stubScope(member(MemberTier.STANDARD_MEMBER));

        assertThat(guard().requireMinimum(5L, 7L, MemberTier.STANDARD_MEMBER))
                .isEqualTo(MemberTier.STANDARD_MEMBER);
    }

    @Test
    void aboveMinimumPasses() {
        stubScope(member(MemberTier.VERIFIED_COMMUNICANT));

        assertThat(guard().requireMinimum(5L, 7L, MemberTier.STANDARD_MEMBER))
                .isEqualTo(MemberTier.VERIFIED_COMMUNICANT);
    }

    @Test
    void tierRanksDefinePrivilegeOrder() {
        assertThat(MemberTier.GUEST.rank())
                .isLessThan(MemberTier.STANDARD_MEMBER.rank());
        assertThat(MemberTier.STANDARD_MEMBER.rank())
                .isLessThan(MemberTier.VERIFIED_COMMUNICANT.rank());
    }

    @Test
    void requireMinimumGrantsAndDeniesByRank() {
        stubScope(member(MemberTier.STANDARD_MEMBER));

        assertThat(guard().requireMinimum(5L, 7L, MemberTier.GUEST))
                .isEqualTo(MemberTier.STANDARD_MEMBER);
        assertThat(guard().requireMinimum(5L, 7L, MemberTier.STANDARD_MEMBER))
                .isEqualTo(MemberTier.STANDARD_MEMBER);
        assertThatThrownBy(() -> guard().requireMinimum(5L, 7L, MemberTier.VERIFIED_COMMUNICANT))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void nullIdsDeny() {
        assertThatThrownBy(() -> guard().effectiveTier(null, 7L))
                .isInstanceOf(TierDenialProblem.class);
        assertThatThrownBy(() -> guard().effectiveTier(5L, null))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void missingMemberDenies() {
        stubScope(null);

        assertThatThrownBy(() -> guard().effectiveTier(5L, 7L))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void memberWithoutChurchDenies() {
        Member member = member(MemberTier.GUEST);
        member.setChurch(null);
        stubScope(member);

        assertThatThrownBy(() -> guard().effectiveTier(5L, 7L))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void crossChurchMemberDenies() {
        stubScope(member(MemberTier.GUEST));

        assertThatThrownBy(() -> guard().effectiveTier(5L, 9L))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void inScopeMemberReturnsTier() {
        stubScope(member(MemberTier.GUEST));

        assertThat(guard().effectiveTier(5L, 7L)).isEqualTo(MemberTier.GUEST);
    }
}
