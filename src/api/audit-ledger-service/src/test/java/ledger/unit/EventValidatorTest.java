package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ledger.domain.EventValidator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// Validates ingest rules for the audit ledger.
// Readers ignore unknown fields. Only known keys are checked.
class EventValidatorTest {

  // Builds a valid event. Each test removes one field.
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
  void validEventPasses() {
    assertTrue(EventValidator.validate(validEvent()).isEmpty());
  }

  @Test
  void nullEventFails() {
    assertEquals(List.of("event: required"), EventValidator.validate(null));
  }

  // Each required text field must be present and not blank.
  @ParameterizedTest
  @ValueSource(strings = {"producer", "event_type", "actor_id"})
  void missingTextFieldFails(String field) {
    Map<String, Object> event = validEvent();
    event.remove(field);
    assertTrue(EventValidator.validate(event).contains(field + ": required"));
  }

  @Test
  void missingChurchIdFails() {
    Map<String, Object> event = validEvent();
    event.remove("church_id");
    assertTrue(EventValidator.validate(event).contains("church_id: required"));
  }

  @Test
  void zeroChurchIdFails() {
    Map<String, Object> event = validEvent();
    event.put("church_id", 0);
    assertTrue(EventValidator.validate(event).contains("church_id: required"));
  }

  @Test
  void missingOccurredAtFails() {
    Map<String, Object> event = validEvent();
    event.remove("occurred_at");
    assertTrue(EventValidator.validate(event).contains("occurred_at: required"));
  }

  @Test
  void badOccurredAtFails() {
    Map<String, Object> event = validEvent();
    event.put("occurred_at", "not-a-time");
    assertTrue(EventValidator.validate(event).contains("occurred_at: invalid"));
  }

  @Test
  void missingVersionFails() {
    Map<String, Object> event = validEvent();
    event.remove("event_schema_version");
    List<String> errors = EventValidator.validate(event);
    assertTrue(errors.contains("event_schema_version: required"));
  }

  @Test
  void unsupportedVersionFails() {
    Map<String, Object> event = validEvent();
    event.put("event_schema_version", 99);
    List<String> errors = EventValidator.validate(event);
    assertTrue(errors.contains("event_schema_version: unsupported"));
  }

  @Test
  void missingBodyKeyFailsWithoutHeader() {
    Map<String, Object> event = validEvent();
    event.remove("idempotency_key");
    List<String> errors = EventValidator.validate(event, null);
    assertTrue(errors.contains("idempotency_key: required"));
  }

  @Test
  void headerKeySatisfiesKeyRule() {
    Map<String, Object> event = validEvent();
    event.remove("idempotency_key");
    assertTrue(EventValidator.validate(event, "hdr-key").isEmpty());
  }

  @Test
  void blankHeaderKeyStillRequiresBodyKey() {
    Map<String, Object> event = validEvent();
    event.remove("idempotency_key");
    List<String> errors = EventValidator.validate(event, "  ");
    assertTrue(errors.contains("idempotency_key: required"));
  }

  @Test
  void eventIdIsOptional() {
    Map<String, Object> event = validEvent();
    event.put("event_id", UUID.randomUUID().toString());
    assertTrue(EventValidator.validate(event).isEmpty());
    event.remove("event_id");
    assertTrue(EventValidator.validate(event).isEmpty());
  }

  @Test
  void badEventIdFails() {
    Map<String, Object> event = validEvent();
    event.put("event_id", "not-a-uuid");
    assertTrue(EventValidator.validate(event).contains("event_id: invalid"));
  }

  // Every contract category must pass validation.
  @ParameterizedTest
  @ValueSource(strings = {"SECURITY", "AUTH", "CREDENTIAL", "PROFILE", "ROLE", "DOMAIN"})
  void knownCategoryPasses(String category) {
    Map<String, Object> event = validEvent();
    event.put("category", category);
    assertTrue(EventValidator.validate(event).isEmpty());
  }

  // Every contract action must pass validation.
  @ParameterizedTest
  @ValueSource(strings = {"AUTH_ATTEMPT", "SESSION_ROTATE", "PASSWORD_ROTATE",
      "CREDENTIAL_ISSUE", "CREDENTIAL_REVOKE", "PROFILE_UPDATE", "ROLE_UPDATE",
      "PERMISSION_UPDATE", "SCOPE_UPDATE", "CHURCH_CREATE", "CHURCH_UPDATE",
      "MEMBER_CREATE", "MEMBER_UPDATE", "WORKFLOW_UPDATE"})
  void knownActionPasses(String action) {
    Map<String, Object> event = validEvent();
    event.put("action", action);
    assertTrue(EventValidator.validate(event).isEmpty());
  }

  // Every contract target and outcome must pass validation.
  @ParameterizedTest
  @ValueSource(strings = {"CHURCH", "MEMBER", "CREDENTIAL", "ROLE", "PROFILE"})
  void knownTargetPasses(String target) {
    Map<String, Object> event = validEvent();
    event.put("target_type", target);
    assertTrue(EventValidator.validate(event).isEmpty());
  }

  @ParameterizedTest
  @ValueSource(strings = {"SUCCESS", "DENIED", "FAILED"})
  void knownOutcomePasses(String outcome) {
    Map<String, Object> event = validEvent();
    event.put("outcome", outcome);
    assertTrue(EventValidator.validate(event).isEmpty());
  }

  @Test
  void unknownCategoryFails() {
    Map<String, Object> event = validEvent();
    event.put("category", "NOPE");
    assertTrue(EventValidator.validate(event).contains("category: unknown"));
    assertFalse(EventValidator.isKnownCategory("NOPE"));
  }

  @Test
  void unknownActionFails() {
    Map<String, Object> event = validEvent();
    event.put("action", "NOPE");
    assertTrue(EventValidator.validate(event).contains("action: unknown"));
    assertFalse(EventValidator.isKnownAction("NOPE"));
  }

  @Test
  void unknownTargetAndOutcomeFail() {
    Map<String, Object> event = validEvent();
    event.put("target_type", "NOPE");
    event.put("outcome", "NOPE");
    List<String> errors = EventValidator.validate(event);
    assertTrue(errors.contains("target_type: unknown"));
    assertTrue(errors.contains("outcome: unknown"));
  }

  @Test
  void unknownFieldsAreIgnored() {
    Map<String, Object> event = validEvent();
    event.put("future_field", "x");
    event.put("extra_nested", Map.of("a", 1));
    assertTrue(EventValidator.validate(event).isEmpty());
  }
}
