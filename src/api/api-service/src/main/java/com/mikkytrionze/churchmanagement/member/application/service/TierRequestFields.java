package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.api.request.TierTransitionRequest;
import com.mikkytrionze.churchmanagement.member.domain.enums.TierOperation;
import com.mikkytrionze.churchmanagement.shared.exception.TierValidationException;
import java.util.Map;

/** Effective request fields shared by tier transition operations. */
final class TierRequestFields {

    private TierRequestFields() {
    }

    static String effectiveReason(TierTransitionRequest request) {
        String reason = request.getReason();
        if (reason != null && !reason.isBlank()) {
            return reason;
        }
        String nested = nestedReason(request.getEvidence());
        if (nested != null) {
            return nested;
        }
        if (request.getOperation() == TierOperation.SUSPEND
                || request.getOperation() == TierOperation.DOWNGRADE
                || request.getOperation() == TierOperation.REVOKE) {
            throw new TierValidationException("A reason is required for this operation");
        }
        return null;
    }

    static String effectiveTargetTier(TierTransitionRequest request) {
        return nestedField(request.getEvidence(), "targetTier");
    }

    private static String nestedReason(Map<String, Object> evidence) {
        return nestedField(evidence, "reason");
    }

    private static String nestedField(Map<String, Object> evidence, String name) {
        if (evidence == null) {
            return null;
        }
        Object nested = evidence.get(name);
        return nested instanceof String text && !text.isBlank() ? text : null;
    }
}
