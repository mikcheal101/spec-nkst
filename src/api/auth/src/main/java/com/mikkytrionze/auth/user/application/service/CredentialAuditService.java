package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.common.application.service.AuditLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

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

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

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

    /**
     * T019 (FR-016 through FR-020, research R-07, Constitution IX).
     *
     * <p>Serializes the secret-safe audit payload with Jackson {@code ObjectMapper} only —
     * no string concatenation or hand-rolled escaping. The payload carries identifiers and
     * reason codes only; callers must never pass plaintext passwords, tokens, or secrets,
     * and this method never reads them.
     *
     * @param action        audit action (e.g. {@link #CREDENTIAL_ROTATED})
     * @param targetUserId  target user id, rendered as {@code resourceId}
     * @param outcome       audit outcome (e.g. {@code SUCCESS})
     * @param reasonCode    reason code (e.g. {@code ROTATED})
     * @param actorUserId   acting user id
     * @param actorUsername acting username
     * @return canonical Jackson-serialized audit payload
     */
    public String toAuditJson(String action, Long targetUserId, String outcome, String reasonCode,
                              Long actorUserId, String actorUsername) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("action", action);
        payload.put("resourceType", RESOURCE_TYPE);
        payload.put("resourceId", targetUserId == null ? null : String.valueOf(targetUserId));
        payload.put("outcome", outcome);
        payload.put("reasonCode", reasonCode);
        payload.put("actorUserId", actorUserId);
        payload.put("actorUsername", actorUsername);
        return OBJECT_MAPPER.writeValueAsString(payload);
    }
}
