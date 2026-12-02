package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.common.application.service.AuditLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Secret-safe audit facade for credential and onboarding events. Callers pass only identifiers
 * and reason codes; no plaintext credential or hash may ever reach this service.
 */
@Service
@RequiredArgsConstructor
public class CredentialAuditService {

    public static final String CREDENTIAL_ISSUED = "CREDENTIAL_ISSUED";
    public static final String CREDENTIAL_ISSUE_FAILED = "CREDENTIAL_ISSUE_FAILED";
    public static final String CREDENTIAL_ROTATED = "CREDENTIAL_ROTATED";
    public static final String CREDENTIAL_ROTATION_DENIED = "CREDENTIAL_ROTATION_DENIED";
    public static final String CREDENTIAL_RESET = "CREDENTIAL_RESET";
    public static final String CREDENTIAL_EXPIRED_DENIED = "CREDENTIAL_EXPIRED_DENIED";
    public static final String ONBOARDING_PROFILE_COMPLETED = "ONBOARDING_PROFILE_COMPLETED";
    public static final String ONBOARDING_PROFILE_INCOMPLETE = "ONBOARDING_PROFILE_INCOMPLETE";
    public static final String CREDENTIAL_BACKFILL_SUMMARY = "CREDENTIAL_BACKFILL_SUMMARY";
    public static final String SECURITY_STATE_DENIED = "SECURITY_STATE_DENIED";

    private static final String RESOURCE_TYPE = "USER";

    private final AuditLogService auditLogService;

    public void record(String action, Long targetUserId, String outcome, String reasonCode,
                       Long actorUserId, String actorUsername) {
        auditLogService.record(action, RESOURCE_TYPE,
                targetUserId == null ? null : String.valueOf(targetUserId),
                outcome, reasonCode, actorUserId, actorUsername, null, null, null, null);
    }

    public void record(String action, Long targetUserId, String outcome, String reasonCode,
                       Long actorUserId, String actorUsername, String safeMetadataJson) {
        auditLogService.record(action, RESOURCE_TYPE,
                targetUserId == null ? null : String.valueOf(targetUserId),
                outcome, reasonCode, actorUserId, actorUsername, null, safeMetadataJson, null, null);
    }
}
