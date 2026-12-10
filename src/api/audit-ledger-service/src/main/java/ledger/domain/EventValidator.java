package ledger.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Pure ingest validator per the audit-event contract schema. Unknown fields pass; event id stays optional.
public final class EventValidator {

  // Single schema version served by version 1.
  public static final int SUPPORTED_SCHEMA_VERSION = 1;

  // Ingest size caps. Breaches fail validation here instead of late at the DB.
  public static final int MAX_IDEMPOTENCY_KEY_LENGTH = 128;
  public static final int MAX_TEXT_FIELD_LENGTH = 1024;
  public static final int MAX_CONTEXT_JSON_LENGTH = 64 * 1024;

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

  // No event-type enum in the contract schema (minLength 1 only). Choice: mirror ACTIONS.
  // Extension rule: a new action adds that event type; split if vocabularies diverge.
  public static final Set<String> EVENT_TYPES = ACTIONS;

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
    checkEventType(event, errors);
    checkEnum(event, errors, "category", CATEGORIES);
    checkEnum(event, errors, "action", ACTIONS);
    checkEnum(event, errors, "target_type", TARGET_TYPES);
    checkEnum(event, errors, "outcome", OUTCOMES);
    checkBlob(event, errors, "before");
    checkBlob(event, errors, "after");
    checkBlob(event, errors, "before_json");
    checkBlob(event, errors, "after_json");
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

  // True when the event type belongs to the allowlist.
  public static boolean isKnownEventType(String value) {
    return value != null && EVENT_TYPES.contains(value);
  }

  private static void requireText(Map<String, Object> event, List<String> e, String f) {
    Object v = event.get(f);
    if (!(v instanceof String text) || text.isBlank()) {
      e.add(f + ": required");
      return;
    }
    checkLength(e, f, text, MAX_TEXT_FIELD_LENGTH);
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
    Object v = (h != null && !h.isBlank()) ? h : event.get("idempotency_key");
    if (!(v instanceof String text) || text.isBlank()) {
      e.add("idempotency_key: required");
      return;
    }
    checkLength(e, "idempotency_key", text, MAX_IDEMPOTENCY_KEY_LENGTH);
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

  // Unknown event types fail. Blank values stay with requireText.
  private static void checkEventType(Map<String, Object> event, List<String> e) {
    Object v = event.get("event_type");
    if (!(v instanceof String text) || text.isBlank()) {
      return;
    }
    if (!EVENT_TYPES.contains(text)) {
      e.add("event_type: unknown");
    }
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

  private static void checkLength(List<String> e, String f, String text, int max) {
    if (text.length() > max) {
      e.add(f + ": too_long");
    }
  }

  // Before/after JSON blobs stay under the context cap. Other forms pass through.
  private static void checkBlob(Map<String, Object> event, List<String> e, String f) {
    Object v = event.get(f);
    if (v instanceof String text && text.length() > MAX_CONTEXT_JSON_LENGTH) {
      e.add(f + ": too_long");
    }
  }
}
