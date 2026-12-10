package ledger.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Pure ingest validator per contracts/audit-event.schema.json.
// Readers ignore unknown fields. Only known keys are read.
// Event identifier stays optional. The server assigns one on append.
public final class EventValidator {

  // Single schema version served by version 1.
  public static final int SUPPORTED_SCHEMA_VERSION = 1;

  // Category values from the contract. Unknown values fail.
  public static final Set<String> CATEGORIES = Set.of(
      "SECURITY", "AUTH", "CREDENTIAL", "PROFILE", "ROLE", "DOMAIN");

  // Action values for FR-011 to FR-013 on one shared ingest path.
  public static final Set<String> ACTIONS = Set.of(
      "AUTH_ATTEMPT", "SESSION_ROTATE", "PASSWORD_ROTATE",
      "CREDENTIAL_ISSUE", "CREDENTIAL_REVOKE",
      "PROFILE_UPDATE", "ROLE_UPDATE", "PERMISSION_UPDATE", "SCOPE_UPDATE",
      "CHURCH_CREATE", "CHURCH_UPDATE",
      "MEMBER_CREATE", "MEMBER_UPDATE", "WORKFLOW_UPDATE");

  // Target and outcome values from the contract. Unknown values fail.
  public static final Set<String> TARGET_TYPES = Set.of(
      "CHURCH", "MEMBER", "CREDENTIAL", "ROLE", "PROFILE");
  public static final Set<String> OUTCOMES = Set.of(
      "SUCCESS", "DENIED", "FAILED");

  private EventValidator() {
  }

  // Validate one decoded ingest body. Unknown fields pass through.
  public static List<String> validate(Map<String, Object> event) {
    return validate(event, null);
  }

  // Validate with header key fallback. Header wins when present.
  public static List<String> validate(Map<String, Object> event, String headerKey) {
    if (event == null) {
      return List.of("event: required");
    }
    List<String> errors = new ArrayList<>();
    requireText(event, errors, "producer");
    requireText(event, errors, "event_type");
    requireText(event, errors, "actor_id");
    requireChurch(event, errors);
    requireOccurredAt(event, errors);
    requireVersion(event, errors);
    requireKey(event, errors, headerKey);
    checkEventId(event, errors);
    checkEnum(event, errors, "category", CATEGORIES);
    checkEnum(event, errors, "action", ACTIONS);
    checkEnum(event, errors, "target_type", TARGET_TYPES);
    checkEnum(event, errors, "outcome", OUTCOMES);
    return Collections.unmodifiableList(errors);
  }

  // True when the value equals the served schema version.
  public static boolean isSupportedVersion(Object value) {
    return value instanceof Number num
        && num.intValue() == SUPPORTED_SCHEMA_VERSION;
  }

  // True when the category belongs to the contract set.
  public static boolean isKnownCategory(String value) {
    return value != null && CATEGORIES.contains(value);
  }

  // True when the action belongs to the FR-011 to FR-013 set.
  public static boolean isKnownAction(String value) {
    return value != null && ACTIONS.contains(value);
  }

  private static void requireText(Map<String, Object> event, List<String> e, String f) {
    Object v = event.get(f);
    if (!(v instanceof String text) || text.isBlank()) {
      e.add(f + ": required");
    }
  }

  private static void requireChurch(Map<String, Object> event, List<String> e) {
    Object v = event.get("church_id");
    if (!(v instanceof Number num) || num.longValue() < 1) {
      e.add("church_id: required");
    }
  }

  private static void requireOccurredAt(Map<String, Object> event, List<String> e) {
    Object v = event.get("occurred_at");
    if (v instanceof Instant) {
      return;
    }
    if (v instanceof String text && !text.isBlank()) {
      try {
        Instant.parse(text);
        return;
      } catch (RuntimeException bad) {
        e.add("occurred_at: invalid");
        return;
      }
    }
    e.add("occurred_at: required");
  }

  private static void requireVersion(Map<String, Object> event, List<String> e) {
    Object v = event.get("event_schema_version");
    if (v == null) {
      e.add("event_schema_version: required");
    } else if (!isSupportedVersion(v)) {
      e.add("event_schema_version: unsupported");
    }
  }

  private static void requireKey(Map<String, Object> event, List<String> e, String h) {
    if (h != null && !h.isBlank()) {
      return;
    }
    Object v = event.get("idempotency_key");
    if (!(v instanceof String text) || text.isBlank()) {
      e.add("idempotency_key: required");
    }
  }

  private static void checkEventId(Map<String, Object> event, List<String> e) {
    Object v = event.get("event_id");
    if (v == null) {
      return;
    }
    if (v instanceof String text && !text.isBlank()) {
      try {
        UUID.fromString(text);
      } catch (RuntimeException bad) {
        e.add("event_id: invalid");
      }
      return;
    }
    e.add("event_id: invalid");
  }

  private static void checkEnum(Map<String, Object> event, List<String> e, String f, Set<String> ok) {
    Object v = event.get(f);
    if (v == null) {
      return;
    }
    if (!(v instanceof String text) || !ok.contains(text)) {
      e.add(f + ": unknown");
    }
  }
}
