package com.mikkytrionze.churchmanagement.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Branch tests for row-locked loads, version checks, and tier reads. */
@ExtendWith(MockitoExtension.class)
class MemberTierTransitionSupportLoadGuardsBranchTest {

    @Mock private MemberRepository memberRepository;
    @Mock private TierScopeResolver scopeResolver;
    @Mock private SecurityUtils securityUtils;
    @Mock private TierAuditEmitter auditEmitter;
    @Mock private MemberEventOutbox outbox;

    private MemberTierTransitionSupport support() {
        return new MemberTierTransitionSupport(memberRepository, scopeResolver, securityUtils, auditEmitter, outbox);
    }

    private Member member(Long id, Long churchId) {
        Member member = new Member();
        member.setId(id);
        member.setTier(MemberTier.STANDARD_MEMBER);
        member.setTierVersion(0L);
        if (churchId != null) {
            Church church = new Church();
            church.setId(churchId);
            member.setChurch(church);
        }
        return member;
    }

    private Member actor(Long id) {
        Member actor = new Member();
        actor.setId(id);
        return actor;
    }

    @Test
    void missingRowDenies() {
        when(memberRepository.findByIdForUpdate(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> support().loadForUpdate(9L, 7L))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void memberWithoutChurchDenies() {
        when(memberRepository.findByIdForUpdate(9L)).thenReturn(Optional.of(member(9L, null)));

        assertThatThrownBy(() -> support().loadForUpdate(9L, 7L))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void crossChurchRowDenies() {
        when(memberRepository.findByIdForUpdate(9L)).thenReturn(Optional.of(member(9L, 8L)));

        assertThatThrownBy(() -> support().loadForUpdate(9L, 7L))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void selfTransitionDeniesForNonAdmin() {
        when(memberRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(member(5L, 7L)));
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor(5L));

        assertThatThrownBy(() -> support().loadForUpdate(5L, 7L))
                .isInstanceOf(TierDenialProblem.class);
    }

    @Test
    void selfTransitionPassesForSuperAdmin() {
        when(memberRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(member(5L, 7L)));
        when(securityUtils.isSuperAdmin()).thenReturn(true);

        assertThat(support().loadForUpdate(5L, 7L).getId()).isEqualTo(5L);
    }

    @Test
    void loadPassesWithoutActor() {
        when(memberRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(member(5L, 7L)));
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);

        assertThat(support().loadForUpdate(5L, 7L).getId()).isEqualTo(5L);
    }

    @Test
    void loadPassesWithActorMissingId() {
        when(memberRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(member(5L, 7L)));
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor(null));

        assertThat(support().loadForUpdate(5L, 7L).getId()).isEqualTo(5L);
    }

    @Test
    void loadPassesWhenMemberHasNoId() {
        Member stored = member(null, 7L);
        when(memberRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(stored));
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor(6L));

        assertThat(support().loadForUpdate(5L, 7L)).isSameAs(stored);
    }

    @Test
    void loadPassesForDifferentActor() {
        when(memberRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(member(5L, 7L)));
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(actor(6L));

        assertThat(support().loadForUpdate(5L, 7L).getId()).isEqualTo(5L);
    }

    @Test
    void nullExpectedVersionConflicts() {
        assertThatThrownBy(() -> support().checkVersion(member(5L, 7L), null))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void mismatchedVersionConflicts() {
        assertThatThrownBy(() -> support().checkVersion(member(5L, 7L), 3L))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void nullStoredVersionDefaultsToZero() {
        Member stored = member(5L, 7L);
        stored.setTierVersion(null);

        support().checkVersion(stored, 0L);
    }

    @Test
    void matchingVersionPasses() {
        support().checkVersion(member(5L, 7L), 0L);
    }

    @Test
    void nullTierReadsAsGuest() {
        Member stored = member(5L, 7L);
        stored.setTier(null);

        assertThat(support().tierOf(stored)).isEqualTo(MemberTier.GUEST);
    }

    @Test
    void storedTierIsReturned() {
        assertThat(support().tierOf(member(5L, 7L))).isEqualTo(MemberTier.STANDARD_MEMBER);
    }
}
