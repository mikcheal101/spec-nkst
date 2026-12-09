package com.mikkytrionze.churchmanagement.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.api.request.TierTransitionRequest;
import com.mikkytrionze.churchmanagement.member.api.response.TierTransitionResponse;
import com.mikkytrionze.churchmanagement.member.domain.enums.TierOperation;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter;
import com.mikkytrionze.churchmanagement.shared.exception.TierValidationException;
import com.mikkytrionze.churchmanagement.shared.security.MemberTierGuard;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Branch tests for reason fallback and target-tier derivation edges. */
@ExtendWith(MockitoExtension.class)
class MemberTierTransitionServiceReasonTargetTierBranchTest {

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
    void blankReasonFallsBackToEvidence() {
        TierTransitionResponse expected = canned();
        when(applier.applySuspend(5L, 7L, 0L, "from-evidence", ACTOR)).thenReturn(expected);

        TierTransitionResponse actual =
                transition(TierOperation.SUSPEND, "  ", Map.of("reason", "from-evidence"));

        assertThat(actual).isSameAs(expected);
    }

    @Test
    void nonTextEvidenceReasonRequiresExplicitReason() {
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);

        TierTransitionRequest request = base().toBuilder().operation(TierOperation.SUSPEND)
                .reason(null).evidence(Map.of("reason", 7)).build();

        assertThatThrownBy(() -> service().transition(request))
                .isInstanceOf(TierValidationException.class);
    }

    @Test
    void missingReasonFailsForSuspendDowngradeAndRevoke() {
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);

        for (TierOperation operation :
                new TierOperation[]{TierOperation.SUSPEND, TierOperation.DOWNGRADE, TierOperation.REVOKE}) {
            TierTransitionRequest request = base().toBuilder().operation(operation)
                    .reason(" ").evidence(null).build();
            assertThatThrownBy(() -> service().transition(request))
                    .as("operation %s", operation)
                    .isInstanceOf(TierValidationException.class);
        }
    }

    @Test
    void missingReasonPassesForUpgrade() {
        TierTransitionResponse expected = canned();
        when(applier.applyUpgrade(5L, 7L, 0L, null, ACTOR)).thenReturn(expected);

        assertThat(transition(TierOperation.UPGRADE_TO_STANDARD, "   ", null)).isSameAs(expected);
    }

    @Test
    void evidenceTargetTierIsUsedForDowngrade() {
        TierTransitionResponse expected = canned();
        when(applier.applyDowngrade(5L, 7L, 0L, "cause", "GUEST", ACTOR)).thenReturn(expected);

        TierTransitionResponse actual = transition(TierOperation.DOWNGRADE, "cause",
                Map.of("targetTier", "GUEST"));

        assertThat(actual).isSameAs(expected);
    }

    @Test
    void blankEvidenceTargetTierResolvesToNull() {
        TierTransitionResponse expected = canned();
        when(applier.applyDowngrade(5L, 7L, 0L, "cause", null, ACTOR)).thenReturn(expected);

        assertThat(transition(TierOperation.DOWNGRADE, "cause", Map.of("targetTier", "  ")))
                .isSameAs(expected);
    }

    @Test
    void nonTextEvidenceTargetTierResolvesToNull() {
        TierTransitionResponse expected = canned();
        when(applier.applyDowngrade(5L, 7L, 0L, "cause", null, ACTOR)).thenReturn(expected);

        assertThat(transition(TierOperation.DOWNGRADE, "cause", Map.of("targetTier", 7)))
                .isSameAs(expected);
    }

    @Test
    void nullReasonFallsBackToEvidence() {
        TierTransitionResponse expected = canned();
        when(applier.applySuspend(5L, 7L, 0L, "nested-cause", ACTOR)).thenReturn(expected);

        assertThat(transition(TierOperation.SUSPEND, null, Map.of("reason", "nested-cause")))
                .isSameAs(expected);
    }

    @Test
    void blankEvidenceReasonStillRequiresExplicitReason() {
        when(scopeResolver.currentActor(7L)).thenReturn(ACTOR);

        TierTransitionRequest request = base().toBuilder().operation(TierOperation.SUSPEND)
                .reason(null).evidence(Map.of("reason", "  ")).build();

        assertThatThrownBy(() -> service().transition(request))
                .isInstanceOf(TierValidationException.class);
    }
}
