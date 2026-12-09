package com.mikkytrionze.churchmanagement.member.api.request;

import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import org.springframework.stereotype.Component;

/**
 * Communicant evidence validator. Approval passes only when baptism details
 * pass approval and communicant details pass approval for the same member.
 * Anything else fails closed with the identical denial.
 */
@Component
public class CommunicantEvidenceValidator {

    /** Validates approved baptism and communicant evidence on one profile. */
    public void validate(MemberProfile profile) {
        if (profile == null) {
            throw new TierDenialProblem();
        }
        if (profile.getBaptismStatus() != MemberProfile.BaptismStatus.BAPTIZED) {
            throw new TierDenialProblem();
        }
        if (profile.getCommunicantStatus() != MemberProfile.CommunicantStatus.COMMUNICANT) {
            throw new TierDenialProblem();
        }
        if (profile.getBaptismDate() == null || profile.getCommunicantDate() == null) {
            throw new TierDenialProblem();
        }
        if (isBlank(profile.getBaptismPlace()) || isBlank(profile.getCommunicantPlace())) {
            throw new TierDenialProblem();
        }
    }

    /**
     * Validates client-supplied transition evidence. Approval requires the
     * baptism status and the communicant status to read APPROVED.
     */
    public void validateEvidence(java.util.Map<String, Object> evidence) {
        if (evidence == null) {
            throw new TierDenialProblem();
        }
        if (!isApprovedStatus(evidence.get("baptism"))) {
            throw new TierDenialProblem();
        }
        if (!isApprovedStatus(evidence.get("communicant"))) {
            throw new TierDenialProblem();
        }
    }

    private boolean isApprovedStatus(Object node) {
        if (node instanceof java.util.Map<?, ?> map) {
            Object status = map.get("status");
            return status instanceof String text && "APPROVED".equalsIgnoreCase(text.trim());
        }
        return false;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
