package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import ledger.domain.EventValidator;
import org.junit.jupiter.api.Test;

// Allowlist and size-cap rules for ingest validation: unknown event_type fails,
// oversized idempotency keys, text fields, and before/after blobs fail fast.
// Plain unit tests: no Spring, no Docker.
class ValidatorAllowlistTest {

  private static Map<String, Object> validEvent() {
    Map<String, Object> event = new HashMap<>();
    event.put("producer", "auth-service");
    event.put("event_type", "AUTH_ATTEMPT");
    event.put("actor_id", "user-1");
    event.put("church_id", 7);
    event.put("occurred_at", "2026-01-01T00:00:00Z");
    event.put("event_schema_version", 1);
    event.put("idempotency_key", "key-1");
    event.put("category", "AUTH");
    event.put("action", "AUTH_ATTEMPT");
    event.put("target_type", "MEMBER");
    event.put("outcome", "SUCCESS");
    return event;
  }

  @Test
  void unknownEventTypeFails() {
    Map<String, Object> event = validEvent();
    event.put("event_type", "NOPE");
    assertTrue(EventValidator.validate(event).contains("event_type: unknown"));
    assertFalse(EventValidator.isKnownEventType("NOPE"));
    assertFalse(EventValidator.isKnownEventType(null));
  }

  @Test
  void knownEventTypesPass() {
    for (String type : EventValidator.EVENT_TYPES) {
      Map<String, Object> event = validEvent();
      event.put("event_type", type);
      assertTrue(EventValidator.validate(event).isEmpty());
      assertTrue(EventValidator.isKnownEventType(type));
    }
  }

  @Test
  void blankEventTypeStaysRequired() {
    Map<String, Object> event = validEvent();
    event.put("event_type", "   ");
    List<String> errors = EventValidator.validate(event);
    assertTrue(errors.contains("event_type: required"));
    assertFalse(errors.contains("event_type: unknown"));
  }

  @Test
  void oversizedIdempotencyKeyFails() {
    Map<String, Object> event = validEvent();
    event.put("idempotency_key", "k".repeat(129));
    assertTrue(EventValidator.validate(event).contains("idempotency_key: too_long"));
  }

  @Test
  void oversizedHeaderKeyFails() {
    List<String> errors = EventValidator.validate(validEvent(), "k".repeat(129));
    assertTrue(errors.contains("idempotency_key: too_long"));
  }

  @Test
  void oversizedTextFieldFails() {
    Map<String, Object> event = validEvent();
    event.put("producer", "p".repeat(1025));
    assertTrue(EventValidator.validate(event).contains("producer: too_long"));
  }

  @Test
  void oversizedBeforeJsonFails() {
    Map<String, Object> event = validEvent();
    event.put("before_json", "b".repeat(64 * 1024 + 1));
    assertTrue(EventValidator.validate(event).contains("before_json: too_long"));
  }

  @Test
  void boundaryValuesPass() {
    Map<String, Object> event = validEvent();
    event.put("idempotency_key", "k".repeat(128));
    event.put("producer", "p".repeat(1024));
    event.put("actor_id", "a".repeat(1024));
    event.put("before_json", "b".repeat(64 * 1024));
    event.put("after_json", "a".repeat(64 * 1024));
    assertTrue(EventValidator.validate(event).isEmpty());
  }
}
