package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import ledger.domain.EventValidator;
import org.junit.jupiter.api.Test;

// Closes the JaCoCo branch gaps left by EventValidatorTest.
// Each test below hits an arm the existing suite never takes:
// null vs unknown enum paths, blank vs missing text, Instant vs
// blank vs bad-format occurred_at, blank vs present idempotency
// keys, absent vs invalid event_id, and non-Number versions.
class ValidatorBranchesTest {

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
  void nonNumberVersionIsUnsupported() {
    assertFalse(EventValidator.isSupportedVersion(null));
    assertFalse(EventValidator.isSupportedVersion("1"));
    Map<String, Object> event = validEvent();
    event.put("event_schema_version", "1");
    assertTrue(EventValidator.validate(event).contains("event_schema_version: unsupported"));
  }

  @Test
  void nullCategoryAndActionAreUnknown() {
    assertFalse(EventValidator.isKnownCategory(null));
    assertFalse(EventValidator.isKnownAction(null));
  }

  @Test
  void blankTextFailsWhilePresentTextPasses() {
    Map<String, Object> blank = validEvent();
    blank.put("producer", "   ");
    assertTrue(EventValidator.validate(blank).contains("producer: required"));
    Map<String, Object> nonString = validEvent();
    nonString.put("actor_id", 42);
    assertTrue(EventValidator.validate(nonString).contains("actor_id: required"));
  }

  @Test
  void instantOccurredAtPasses() {
    Map<String, Object> event = validEvent();
    event.put("occurred_at", Instant.parse("2026-01-01T00:00:00Z"));
    assertTrue(EventValidator.validate(event).isEmpty());
  }

  @Test
  void blankOccurredAtRequiresValue() {
    Map<String, Object> event = validEvent();
    event.put("occurred_at", "   ");
    assertTrue(EventValidator.validate(event).contains("occurred_at: required"));
  }

  @Test
  void nonStringOccurredAtRequiresValue() {
    Map<String, Object> event = validEvent();
    event.put("occurred_at", 42);
    assertTrue(EventValidator.validate(event).contains("occurred_at: required"));
  }

  @Test
  void blankBodyKeyFailsEvenWithBlankHeader() {
    Map<String, Object> event = validEvent();
    event.put("idempotency_key", "  ");
    assertTrue(EventValidator.validate(event, null).contains("idempotency_key: required"));
    assertTrue(EventValidator.validate(event, "  ").contains("idempotency_key: required"));
  }

  @Test
  void presentBodyKeyPassesWithBlankHeader() {
    assertTrue(EventValidator.validate(validEvent(), "  ").isEmpty());
  }

  @Test
  void blankEventIdIsInvalid() {
    Map<String, Object> event = validEvent();
    event.put("event_id", "  ");
    assertTrue(EventValidator.validate(event).contains("event_id: invalid"));
  }

  @Test
  void nonStringEventIdIsInvalid() {
    Map<String, Object> event = validEvent();
    event.put("event_id", 42);
    assertTrue(EventValidator.validate(event).contains("event_id: invalid"));
  }

  @Test
  void absentEnumIsIgnored() {
    Map<String, Object> event = validEvent();
    event.remove("category");
    event.remove("action");
    assertTrue(EventValidator.validate(event).isEmpty());
  }

  @Test
  void nonStringEnumIsUnknown() {
    Map<String, Object> event = validEvent();
    event.put("category", 42);
    event.put("action", 42);
    assertTrue(EventValidator.validate(event).contains("category: unknown"));
    assertTrue(EventValidator.validate(event).contains("action: unknown"));
  }
}
