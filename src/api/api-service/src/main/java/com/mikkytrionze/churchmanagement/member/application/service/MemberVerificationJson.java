package com.mikkytrionze.churchmanagement.member.application.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Stateless JSON, envelope, and text helpers for the verification ledger.
 *
 * <p>Timestamps truncate to whole seconds so a database round-trip formats
 * back to the identical string and idempotent replays stay byte-identical.
 */
public final class MemberVerificationJson {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private MemberVerificationJson() {
    }

    public static LocalDateTime effectiveNow() {
        return OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS).toLocalDateTime();
    }

    public static String toJsonArray(List<String> items) {
        try {
            return OBJECT_MAPPER.writeValueAsString(items == null ? List.of() : items);
        } catch (JsonProcessingException failed) {
            throw new IllegalStateException("Unable to serialise verification text list", failed);
        }
    }

    public static List<String> parseJsonStringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> parsed = OBJECT_MAPPER.readValue(json, new TypeReference<List<String>>() {
            });
            List<String> cleaned = new ArrayList<>();
            if (parsed != null) {
                for (String item : parsed) {
                    if (item != null && !item.isBlank()) {
                        cleaned.add(item);
                    }
                }
            }
            return List.copyOf(cleaned);
        } catch (JsonProcessingException | IllegalArgumentException notJson) {
            return List.of(json);
        }
    }

    public static String envelope(List<String> reasons, List<String> steps, String note,
            Object profileId, Long churchId) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("reasons", reasons == null ? List.of() : reasons);
        detail.put("correctionSteps", steps == null ? List.of() : steps);
        if (note != null && !note.isBlank()) {
            detail.put("note", note);
        }
        if (profileId != null) {
            detail.put("profileId", profileId);
        }
        putAuditContext(detail, churchId);
        return toDetailJson(detail);
    }

    public static String resubmitEnvelope(Map<String, Object> payload, Long churchId) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("reasons", List.of());
        detail.put("correctionSteps", List.of());
        detail.put("payload", payload == null ? Map.of() : payload);
        putAuditContext(detail, churchId);
        return toDetailJson(detail);
    }

    public static void putAuditContext(Map<String, Object> detail, Long churchId) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        List<String> roles = authentication == null ? List.of() : authentication
                .getAuthorities().stream()
                .map(granted -> granted == null ? null : granted.getAuthority())
                .filter(authority -> authority != null && !authority.isBlank())
                .sorted().toList();
        detail.put("roles", roles);
        detail.put("scope", churchId == null ? null : "church:" + churchId);
    }

    public static String toDetailJson(Map<String, Object> detail) {
        try {
            return OBJECT_MAPPER.writeValueAsString(detail);
        } catch (JsonProcessingException failed) {
            throw new IllegalStateException("Unable to serialise verification audit detail",
                    failed);
        }
    }

    public static Map<String, String> parseEnvelope(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, Object> parsed =
                    OBJECT_MAPPER.readValue(json, new TypeReference<Map<String, Object>>() {
                    });
            Map<String, String> flattened = new LinkedHashMap<>();
            if (parsed != null) {
                for (Map.Entry<String, Object> entry : parsed.entrySet()) {
                    Object value = entry.getValue();
                    if (value instanceof List<?> list) {
                        flattened.put(entry.getKey(), toJsonArray(
                                list.stream().map(String::valueOf).toList()));
                    } else if (value != null) {
                        flattened.put(entry.getKey(), String.valueOf(value));
                    }
                }
            }
            return flattened;
        } catch (JsonProcessingException | IllegalArgumentException notJson) {
            return Map.of("note", json);
        }
    }

    public static List<String> cleanTextList(List<String> items) {
        if (items == null) {
            return List.of();
        }
        List<String> cleaned = new ArrayList<>();
        for (String item : items) {
            if (item != null && !item.isBlank()) {
                cleaned.add(item.trim());
            }
        }
        return List.copyOf(cleaned);
    }

    public static Long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        return null;
    }

    public static Object parseProfileId(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException notNumeric) {
            return value;
        }
    }

    public static String toTimestampString(Object value) {
        if (value instanceof Timestamp timestamp) {
            return timestamp.toLocalDateTime().toString();
        }
        if (value instanceof LocalDateTime dateTime) {
            return dateTime.toString();
        }
        return value == null ? null : String.valueOf(value);
    }
}
