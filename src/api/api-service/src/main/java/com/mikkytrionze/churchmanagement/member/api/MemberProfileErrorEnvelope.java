package com.mikkytrionze.churchmanagement.member.api;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * T044 (019-member-mobile-onboarding): contract error envelope for the member
 * profile surface ({@code contracts/profile-contract.md} section 2.x).
 *
 * <p>Every error body is {@code status}, {@code error}, {@code message},
 * {@code requestId}; validation errors add {@code fields}, conflict errors add
 * {@code conflictingField}. The shared {@code GlobalExceptionHandler} shape
 * ({@code error} as reason phrase, {@code code} field, {@code correlationId}
 * instead of {@code requestId}) cannot express this envelope, so profile paths
 * render it here. Use is strictly scoped to URIs under
 * {@link #PROFILE_PATH_PREFIX}; every other path keeps the global behavior.
 */
public final class MemberProfileErrorEnvelope {

    /** P1–P4 routes live under this prefix; nothing else may use this envelope. */
    public static final String PROFILE_PATH_PREFIX = "/api/v1/members/me/profile";

    private MemberProfileErrorEnvelope() {
    }

    public static boolean isProfilePath(String uri) {
        return uri != null && uri.startsWith(PROFILE_PATH_PREFIX);
    }

    public static Map<String, Object> body(int status, String error, String message,
            String requestId, Map<String, String> fields, String conflictingField) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("status", status);
        envelope.put("error", error);
        envelope.put("message", message);
        envelope.put("requestId", requestId);
        if (fields != null && !fields.isEmpty()) {
            envelope.put("fields", fields);
        }
        if (conflictingField != null) {
            envelope.put("conflictingField", conflictingField);
        }
        return envelope;
    }
}
