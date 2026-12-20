package com.mikkytrionze.churchmanagement.member.api;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Parsed body of the restricted-feature access request. */
record RestrictedAccessRequest(String feature, Long churchId, Map<String, String> fields) {

    /** The only restricted feature in user scope. Directory and workflow surfaces are rejected. */
    private static final Set<String> RESTRICTED_FEATURES = Set.of("contributions");

    static RestrictedAccessRequest parse(Map<String, Object> body) {
        Map<String, Object> request = body == null ? Map.of() : body;
        Map<String, String> fields = new LinkedHashMap<>();
        String feature = textOrNull(request.get("feature"));
        if (feature == null) {
            fields.put("feature", "feature is required");
        } else if (!RESTRICTED_FEATURES.contains(feature)) {
            fields.put("feature", "feature must be contributions");
        }
        Long churchId = longOrNull(request.get("churchId"));
        if (churchId == null) {
            fields.put("churchId", "churchId is required");
        }
        return new RestrictedAccessRequest(feature, churchId, fields);
    }

    boolean valid() {
        return fields.isEmpty();
    }

    private static String textOrNull(Object raw) {
        if (raw instanceof String text && !text.isBlank()) {
            return text;
        }
        return null;
    }

    private static Long longOrNull(Object raw) {
        if (raw instanceof Number number) {
            return number.longValue();
        }
        if (raw instanceof String text && !text.isBlank()) {
            try {
                return Long.parseLong(text.trim());
            } catch (NumberFormatException notNumeric) {
                return null;
            }
        }
        return null;
    }
}
