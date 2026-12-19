package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.mikkytrionze.churchmanagement.member.api.request.TierTransitionRequest;
import com.mikkytrionze.churchmanagement.member.domain.enums.TierOperation;
import com.mikkytrionze.churchmanagement.shared.exception.TierValidationException;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Closeout coverage for the effective-reason helper: the ungated-operation
 * null return, the gated-operation throw and the nested-evidence fallback.
 */
class TierRequestFieldsCloseoutTest {

    private static TierTransitionRequest request(TierOperation operation,
            String reason, Map<String, Object> evidence) {
        return TierTransitionRequest.builder().targetMemberId(1L).churchId(7L)
                .operation(operation).expectedVersion(0L).reason(reason)
                .evidence(evidence).build();
    }

    @Test
    void nullReasonForUngatedOperationReturnsNull() {
        assertNull(TierRequestFields.effectiveReason(
                request(TierOperation.REINSTATE, null, null)));
    }

    @Test
    void revokeWithoutReasonThrows() {
        assertThrows(TierValidationException.class, () -> TierRequestFields.effectiveReason(
                request(TierOperation.REVOKE, null, null)));
    }

    @Test
    void blankReasonFallsBackToNestedEvidence() {
        assertEquals("appeal", TierRequestFields.effectiveReason(request(
                TierOperation.REINSTATE, "  ", Map.of("reason", "appeal"))));
    }
}
