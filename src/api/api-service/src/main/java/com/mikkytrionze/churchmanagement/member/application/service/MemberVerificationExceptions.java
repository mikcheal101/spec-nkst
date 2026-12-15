package com.mikkytrionze.churchmanagement.member.application.service;

import java.util.Map;

/**
 * Contract exception vocabulary for the member verification surfaces.
 *
 * <p>Extended by {@link MemberVerificationService} so existing
 * {@code MemberVerificationService.*} references keep resolving while the
 * transition logic lives in the focused decision services. Controllers
 * translate each type to the verification-contract error envelope.
 */
public class MemberVerificationExceptions {

    protected MemberVerificationExceptions() {
    }

    /** Caller lacks admin authority: maps to {@code 403 ADMIN_ONLY}. */
    public static final class VerificationAdminOnlyException extends RuntimeException {
        public VerificationAdminOnlyException() {
            super("Admin authority is required for this verification transition");
        }
    }

    /** Reviewer decided their own submission: maps to {@code 403 SELF_APPROVAL_DENIED}. */
    public static final class VerificationSelfApprovalException extends RuntimeException {
        public VerificationSelfApprovalException() {
            super("Reviewers must not decide their own submission");
        }
    }

    /** Malformed versioned-decision input: maps to {@code 400} with {@code fields}. */
    public static final class VerificationBadRequestException extends RuntimeException {
        private final Map<String, String> fields;

        public VerificationBadRequestException(Map<String, String> fields) {
            super("Verification review input is malformed");
            this.fields = Map.copyOf(fields);
        }

        public Map<String, String> getFields() {
            return fields;
        }
    }

    /** Stale version on a versioned decision: maps to {@code 409}. No state change. */
    public static final class VerificationConflictException extends RuntimeException {
        private final String currentStatus;
        private final String requestedStatus;
        private final Integer currentVersion;
        private final int requestedVersion;

        public VerificationConflictException(String currentStatus, String requestedStatus,
                Integer currentVersion, int requestedVersion) {
            super("Verification review version is stale;"
                    + " read again and retry with the newest version");
            this.currentStatus = currentStatus;
            this.requestedStatus = requestedStatus;
            this.currentVersion = currentVersion;
            this.requestedVersion = requestedVersion;
        }

        public String getCurrentStatus() {
            return currentStatus;
        }

        public String getRequestedStatus() {
            return requestedStatus;
        }

        public Integer getCurrentVersion() {
            return currentVersion;
        }

        public int getRequestedVersion() {
            return requestedVersion;
        }
    }

    /** Concurrent first-write lost the audit race: carries the stored replay. */
    public static final class AuditDuplicateReplayException extends RuntimeException {
        private final Map<String, Object> replay;

        public AuditDuplicateReplayException(Map<String, Object> replay) {
            super("Audit idempotency race resolved to stored replay");
            this.replay = replay;
        }

        public Map<String, Object> getReplay() {
            return replay;
        }
    }

    /** Audit write failed: decision fails with no partial state. Maps to {@code 500}. */
    public static final class VerificationAuditWriteFailedException extends RuntimeException {
        public VerificationAuditWriteFailedException(Throwable cause) {
            super("Verification decision could not be recorded. Please try again later.",
                    cause);
        }
    }

    /** Target church differs from the member church: maps to {@code 403 CROSS_CHURCH_DENIED}. */
    public static final class VerificationCrossChurchException extends RuntimeException {
        public VerificationCrossChurchException() {
            super("Request targets a church outside the member scope");
        }
    }

    /** Missing or invalid input: maps to {@code 422 VALIDATION_FAILED} with {@code fields}. */
    public static final class VerificationValidationException extends RuntimeException {
        private final Map<String, String> fields;

        public VerificationValidationException(Map<String, String> fields) {
            super("Verification input validation failed");
            this.fields = Map.copyOf(fields);
        }

        public Map<String, String> getFields() {
            return fields;
        }
    }

    /** Move is not in the transition table: maps to {@code 422 INVALID_TRANSITION}. */
    public static final class VerificationTransitionException extends RuntimeException {
        private final String currentStatus;
        private final String requestedStatus;

        public VerificationTransitionException(String currentStatus, String requestedStatus) {
            super("Invalid verification transition from " + currentStatus + " to "
                    + requestedStatus);
            this.currentStatus = currentStatus;
            this.requestedStatus = requestedStatus;
        }

        public String getCurrentStatus() {
            return currentStatus;
        }

        public String getRequestedStatus() {
            return requestedStatus;
        }
    }

    /** Member action not permitted in the current status: maps to {@code 403 STATUS_GATED}. */
    public static final class VerificationGatedException extends RuntimeException {
        private final String currentStatus;
        private final String requestedStatus;

        public VerificationGatedException(String currentStatus, String requestedStatus) {
            super("Current verification status " + currentStatus
                    + " does not permit this action");
            this.currentStatus = currentStatus;
            this.requestedStatus = requestedStatus;
        }

        public String getCurrentStatus() {
            return currentStatus;
        }

        public String getRequestedStatus() {
            return requestedStatus;
        }
    }

    /** Unknown member identifier: maps to {@code 422 VALIDATION_FAILED}, never 404. */
    public static final class VerificationSubjectNotFoundException extends RuntimeException {
        private final Long memberId;

        public VerificationSubjectNotFoundException(Long memberId) {
            super("Member " + memberId + " does not exist");
            this.memberId = memberId;
        }

        public Long getMemberId() {
            return memberId;
        }
    }
}
