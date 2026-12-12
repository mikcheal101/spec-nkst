package contrib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import contrib.domain.ContributionAuditEvent;
import contrib.domain.ContributionAuditEvent.EntityType;
import jakarta.persistence.Column;
import java.lang.reflect.Field;
import java.time.Instant;
import org.junit.jupiter.api.Test;

// Audit validation contract: action and reasonCode hold 1 to 128 characters,
// matching the VARCHAR(128) columns, and reject anything outside the range.
class ContributionAuditEventValidationTest {

  static final Instant OCCURRED = Instant.parse("2026-12-10T10:00:00Z");

  // Action vocabulary stays short codes; 128 is fine, 129 fails.
  @Test
  void actionHoldsOneToHundredTwentyEight() {
    assertEquals("x", event("x", "r").getAction());
    assertEquals(128, event("a".repeat(128), "r").getAction().length());
    assertThrows(IllegalArgumentException.class, () -> event("", "r"));
    assertThrows(IllegalArgumentException.class, () -> event("a".repeat(129), "r"));
    assertThrows(NullPointerException.class, () -> event(null, "r"));
  }

  // Reason codes mirror the action bound so denial codes never overflow.
  @Test
  void reasonCodeHoldsOneToHundredTwentyEight() {
    assertEquals("y", event("x", "y").getReasonCode());
    assertEquals(128, event("x", "r".repeat(128)).getReasonCode().length());
    assertThrows(IllegalArgumentException.class, () -> event("x", ""));
    assertThrows(IllegalArgumentException.class, () -> event("x", "r".repeat(129)));
    assertThrows(NullPointerException.class, () -> event("x", null));
  }

  // Columns declare the same 128 bound the constructor enforces.
  @Test
  void columnsDeclare128() throws Exception {
    assertEquals(128, length("action"));
    assertEquals(128, length("reasonCode"));
  }

  // Stored facts round-trip every field including the boundary lengths.
  @Test
  void boundaryValuesRoundTrip() {
    ContributionAuditEvent saved = event("a".repeat(128), "r".repeat(128));
    assertEquals(1L, saved.getChurchId());
    assertEquals("admin-1", saved.getActorId());
    assertEquals(EntityType.CONTRIBUTION, saved.getEntityType());
    assertEquals(7L, saved.getEntityId());
    assertEquals(OCCURRED, saved.getOccurredAt());
    assertTrue(saved.getId() == null);
  }

  private static int length(String field) throws Exception {
    Field declared = ContributionAuditEvent.class.getDeclaredField(field);
    return declared.getAnnotation(Column.class).length();
  }

  private static ContributionAuditEvent event(String action, String reason) {
    return new ContributionAuditEvent(1L, "admin-1", action,
        EntityType.CONTRIBUTION, 7L, reason, OCCURRED);
  }
}
