package com.mikkytrionze.churchmanagement.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.api.request.TierTransitionRequest;
import com.mikkytrionze.churchmanagement.member.api.response.TierTransitionResponse;
import com.mikkytrionze.churchmanagement.member.domain.enums.TierOperation;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import com.mikkytrionze.churchmanagement.shared.exception.TierValidationException;
import com.mikkytrionze.churchmanagement.shared.security.MemberTierGuard;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Branch tests for request validation, operation routing, and denial rows. */
@ExtendWith(MockitoExtension.class)
class MemberTierTransitionServiceValidationOperationsBranchTest {

    @Mock private MemberTierTransitionApplier applier;
    @Mock private MemberTierTransitionSupport support;
    @Mock private TierScopeResolver scopeResolver;
    @Mock private SecurityUtils securityUtils;
    @Mock private TierAuditEmitter auditEmitter;
    @Mock private MemberRepository memberRepository;

    private static final TierScopeResolver.Actor ACTOR =
            new TierScopeResolver.Actor(2L, "clerk", "CLERK", "7");

    private MemberTierTransitionService service() {
        return new MemberTierTransitionService(applier, support, scopeResolver, securityUtils, auditEmitter,
                memberRepository, new MemberTierGuard(memberRepository));
    }

    private TierTransitionResponse canned() {
        return TierTransitionResponse.builder().memberId("5").churchId("7")
                .beforeTier("GUEST").afterTier("STANDARD_MEMBER").version(1L)
                .correlationId("corr-1").build();
    }

    private TierTransitionRequest base() {
        return TierTransitionRequest.builder().targetMemberId(5L).churchId(7L)
                .operation(TierOperation.UPGRADE_TO_STANDARD).expectedVersion(0L).build();
    }

    private TierTransitionResponse transition(TierOperation operation, String reason, Map<String, Object> evidence) {
        TierTransitionRequest request = base().toBuilder().operation(operation)
                .reason(reason).evidence(evidence).build();
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);
        return service().transition(request);
    }

    @Test
    void nullRequestFails() {
        assertThatThrownBy(() -> service().transition(null))
                .isInstanceOf(TierValidationException.class);
    }

    @Test
    void missingFieldsFail() {
        assertThatThrownBy(() -> service().transition(TierTransitionRequest.builder().build()))
                .isInstanceOf(TierValidationException.class);
        assertThatThrownBy(() -> service().transition(
                TierTransitionRequest.builder().churchId(7L).operation(TierOperation.SUSPEND)
                        .expectedVersion(0L).build()))
                .isInstanceOf(TierValidationException.class);
        assertThatThrownBy(() -> service().transition(
                TierTransitionRequest.builder().targetMemberId(5L).operation(TierOperation.SUSPEND)
                        .expectedVersion(0L).build()))
                .isInstanceOf(TierValidationException.class);
        assertThatThrownBy(() -> service().transition(
                TierTransitionRequest.builder().targetMemberId(5L).churchId(7L)
                        .expectedVersion(0L).build()))
                .isInstanceOf(TierValidationException.class);
        assertThatThrownBy(() -> service().transition(
                TierTransitionRequest.builder().targetMemberId(5L).churchId(7L)
                        .operation(TierOperation.SUSPEND).build()))
                .isInstanceOf(TierValidationException.class);
    }

    @Test
    void upgradeOperationDelegates() {
        TierTransitionResponse expected = canned();
        when(applier.applyUpgrade(5L, 7L, 0L, null, ACTOR)).thenReturn(expected);

        assertThat(transition(TierOperation.UPGRADE_TO_STANDARD, null, null)).isSameAs(expected);
    }

    @Test
    void approveOperationDelegates() {
        TierTransitionResponse expected = canned();
        when(applier.applyApprove(5L, 7L, 0L, null, ACTOR)).thenReturn(expected);

        assertThat(transition(TierOperation.APPROVE_TO_VERIFIED, null, null)).isSameAs(expected);
    }

    @Test
    void suspendOperationUsesReason() {
        TierTransitionResponse expected = canned();
        when(applier.applySuspend(5L, 7L, 0L, "cause", ACTOR)).thenReturn(expected);

        assertThat(transition(TierOperation.SUSPEND, "cause", null)).isSameAs(expected);
    }

    @Test
    void downgradeOperationDerivesTargetTier() {
        TierTransitionResponse expected = canned();
        when(applier.applyDowngrade(5L, 7L, 0L, "cause", null, ACTOR)).thenReturn(expected);

        assertThat(transition(TierOperation.DOWNGRADE, "cause", null)).isSameAs(expected);
    }

    @Test
    void revokeOperationUsesReason() {
        TierTransitionResponse expected = canned();
        when(applier.applyRevoke(5L, 7L, 0L, "cause", ACTOR)).thenReturn(expected);

        assertThat(transition(TierOperation.REVOKE, "cause", null)).isSameAs(expected);
    }

    @Test
    void reinstateOperationDelegates() {
        TierTransitionResponse expected = canned();
        when(applier.applyReinstate(5L, 7L, 0L, ACTOR)).thenReturn(expected);

        assertThat(transition(TierOperation.REINSTATE, null, null)).isSameAs(expected);
    }

    @Test
    void denialRecordsBlockedAndRethrows() {
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(applier.applyUpgrade(5L, 7L, 0L, null, ACTOR)).thenThrow(new TierDenialProblem());

        assertThatThrownBy(() -> service().transition(base()))
                .isInstanceOf(TierDenialProblem.class);
        verify(auditEmitter).recordBlocked(ACTOR, 7L, 5L, "TIER_DENIED");
    }

    @Test
    void successRecordsNoBlockedRow() {
        TierTransitionResponse expected = canned();
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(applier.applyUpgrade(5L, 7L, 0L, null, ACTOR)).thenReturn(expected);

        service().transition(base());

        verify(auditEmitter, never()).recordBlocked(any(), any(), anyLong(), any());
    }
}
