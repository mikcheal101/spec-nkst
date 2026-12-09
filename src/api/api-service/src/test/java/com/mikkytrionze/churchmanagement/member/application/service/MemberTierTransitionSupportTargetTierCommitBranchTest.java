package com.mikkytrionze.churchmanagement.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.member.tier.MemberTierChangedEvent;
import com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter;
import com.mikkytrionze.churchmanagement.shared.audit.MemberTierAuditPayload;
import com.mikkytrionze.churchmanagement.shared.exception.TierValidationException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Branch tests for target-tier parsing, reason rules, and audit commits. */
@ExtendWith(MockitoExtension.class)
class MemberTierTransitionSupportTargetTierCommitBranchTest {

    @Mock private MemberRepository memberRepository;
    @Mock private TierScopeResolver scopeResolver;
    @Mock private SecurityUtils securityUtils;
    @Mock private TierAuditEmitter auditEmitter;
    @Mock private MemberEventOutbox outbox;

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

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

    @Test
    void blankTargetStepsDownFromVerified() {
        assertThat(support().parseTargetTier(null, MemberTier.VERIFIED_COMMUNICANT))
                .isEqualTo(MemberTier.STANDARD_MEMBER);
        assertThat(support().parseTargetTier("  ", MemberTier.VERIFIED_COMMUNICANT))
                .isEqualTo(MemberTier.STANDARD_MEMBER);
    }

    @Test
    void blankTargetStepsDownToGuest() {
        assertThat(support().parseTargetTier(null, MemberTier.STANDARD_MEMBER))
                .isEqualTo(MemberTier.GUEST);
        assertThat(support().parseTargetTier(null, MemberTier.GUEST)).isEqualTo(MemberTier.GUEST);
    }

    @Test
    void standardAliasesResolve() {
        assertThat(support().parseTargetTier("standard", MemberTier.VERIFIED_COMMUNICANT))
                .isEqualTo(MemberTier.STANDARD_MEMBER);
        assertThat(support().parseTargetTier(" STANDARD_MEMBER ", MemberTier.VERIFIED_COMMUNICANT))
                .isEqualTo(MemberTier.STANDARD_MEMBER);
    }

    @Test
    void guestAliasResolves() {
        assertThat(support().parseTargetTier("Guest", MemberTier.STANDARD_MEMBER))
                .isEqualTo(MemberTier.GUEST);
    }

    @Test
    void unknownTargetTierFails() {
        assertThatThrownBy(() -> support().parseTargetTier("archbishop", MemberTier.STANDARD_MEMBER))
                .isInstanceOf(TierValidationException.class);
    }

    @Test
    void blankReasonFails() {
        assertThatThrownBy(() -> support().requireReason(null))
                .isInstanceOf(TierValidationException.class);
        assertThatThrownBy(() -> support().requireReason("  "))
                .isInstanceOf(TierValidationException.class);
    }

    @Test
    void reasonIsReturned() {
        assertThat(support().requireReason("misconduct")).isEqualTo("misconduct");
    }

    @Test
    void commitBumpsVersionAndPublishesWithoutTransaction() {
        Member stored = member(5L, 7L);
        when(auditEmitter.recordSuccess(any(), any(), any(), any(), any(), any()))
                .thenReturn(MemberTierAuditPayload.builder().correlationId("corr-1").build());
        when(outbox.enqueueTierChanged(any(), any(MemberTierChangedEvent.class)))
                .thenReturn(new MemberEventOutbox.Enqueued(11L, "evt-1"));

        var response = support().commit(stored, "GUEST", "STANDARD_MEMBER", "TIER_UPGRADED",
                new TierScopeResolver.Actor(2L, "clerk", "CLERK", "7"), 7L);

        assertThat(stored.getTierVersion()).isEqualTo(1L);
        assertThat(response.getVersion()).isEqualTo(1L);
        assertThat(response.getMemberId()).isEqualTo("5");
        assertThat(response.getChurchId()).isEqualTo("7");
        assertThat(response.getCorrelationId()).isEqualTo("corr-1");
        verify(memberRepository).save(stored);
        verify(outbox, never()).dispatch(anyLong());
    }

    @Test
    void commitDefaultsNullIdsAndVersion() {
        Member stored = member(null, null);
        stored.setTierVersion(null);
        when(auditEmitter.recordSuccess(any(), any(), any(), any(), any(), any()))
                .thenReturn(MemberTierAuditPayload.builder().build());
        when(outbox.enqueueTierChanged(any(), any(MemberTierChangedEvent.class)))
                .thenReturn(new MemberEventOutbox.Enqueued(null, "evt-2"));

        var response = support().commit(stored, "GUEST", "GUEST", "TIER_REINSTATED",
                new TierScopeResolver.Actor(null, "unknown", "UNKNOWN", null), null);

        assertThat(stored.getTierVersion()).isEqualTo(1L);
        assertThat(response.getMemberId()).isNull();
        assertThat(response.getChurchId()).isNull();
    }

    @Test
    void commitDefersDispatchUntilAfterCommit() {
        TransactionSynchronizationManager.initSynchronization();
        Member stored = member(5L, 7L);
        when(auditEmitter.recordSuccess(any(), any(), any(), any(), any(), any()))
                .thenReturn(MemberTierAuditPayload.builder().correlationId("corr-2").build());
        when(outbox.enqueueTierChanged(any(), any(MemberTierChangedEvent.class)))
                .thenReturn(new MemberEventOutbox.Enqueued(12L, "evt-3"));

        support().commit(stored, "GUEST", "STANDARD_MEMBER", "TIER_UPGRADED",
                new TierScopeResolver.Actor(2L, "clerk", "CLERK", "7"), 7L);

        assertThat(TransactionSynchronizationManager.getSynchronizations()).hasSize(1);
        TransactionSynchronization sync = TransactionSynchronizationManager.getSynchronizations().get(0);
        sync.afterCommit();
        verify(outbox).dispatch(12L);
    }

    @Test
    void commitSwallowsBrokerFailureAfterCommit() {
        TransactionSynchronizationManager.initSynchronization();
        Member stored = member(5L, 7L);
        when(auditEmitter.recordSuccess(any(), any(), any(), any(), any(), any()))
                .thenReturn(MemberTierAuditPayload.builder().correlationId("corr-3").build());
        when(outbox.enqueueTierChanged(any(), any(MemberTierChangedEvent.class)))
                .thenReturn(new MemberEventOutbox.Enqueued(13L, "evt-4"));
        org.mockito.Mockito.doThrow(new RuntimeException("broker down")).when(outbox).dispatch(13L);

        support().commit(stored, "GUEST", "STANDARD_MEMBER", "TIER_UPGRADED",
                new TierScopeResolver.Actor(2L, "clerk", "CLERK", "7"), 7L);

        TransactionSynchronization sync = TransactionSynchronizationManager.getSynchronizations().get(0);
        sync.afterCommit();
        verify(outbox).dispatch(13L);
    }
}
