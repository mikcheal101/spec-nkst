package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import contrib.domain.ContributionAuditEvent;
import contrib.domain.ContributionAuditEvent.EntityType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

// Pure unit checks for the immutable audit fact and its payload serialization.
class ContributionAuditEventTest {

  private static final Instant OCCURRED = Instant.parse("2026-12-10T10:00:00Z");

  private static ContributionAuditEvent event() {
    return new ContributionAuditEvent(1L, "admin-1", "CATEGORY_UPDATED",
        EntityType.CATEGORY, 7L, "ADMIN_REQUEST", OCCURRED);
  }

  private static ContributionAuditEvent bare() throws Exception {
    Constructor<ContributionAuditEvent> constructor =
        ContributionAuditEvent.class.getDeclaredConstructor();
    constructor.setAccessible(true);
    return constructor.newInstance();
  }

  private static void invoke(Object target, String name) throws Exception {
    Method method = target.getClass().getDeclaredMethod(name);
    method.setAccessible(true);
    method.invoke(target);
  }

  @Test
  void constructorStoresEveryField() {
    ContributionAuditEvent saved = event();

    assertEquals(1L, saved.getChurchId());
    assertEquals("admin-1", saved.getActorId());
    assertEquals("CATEGORY_UPDATED", saved.getAction());
    assertEquals(EntityType.CATEGORY, saved.getEntityType());
    assertEquals(7L, saved.getEntityId());
    assertEquals("ADMIN_REQUEST", saved.getReasonCode());
    assertEquals(OCCURRED, saved.getOccurredAt());
    assertNull(saved.getId());
    assertEquals(2, EntityType.values().length);
  }

  @Test
  void constructorRejectsMissingRequiredFields() {
    assertThrows(NullPointerException.class, () -> new ContributionAuditEvent(
        null, "a", "x", EntityType.CATEGORY, 1L, "r", OCCURRED));
    assertThrows(NullPointerException.class, () -> new ContributionAuditEvent(
        1L, null, "x", EntityType.CATEGORY, 1L, "r", OCCURRED));
    assertThrows(NullPointerException.class, () -> new ContributionAuditEvent(
        1L, "a", null, EntityType.CATEGORY, 1L, "r", OCCURRED));
    assertThrows(NullPointerException.class, () -> new ContributionAuditEvent(
        1L, "a", "x", null, 1L, "r", OCCURRED));
    assertThrows(NullPointerException.class, () -> new ContributionAuditEvent(
        1L, "a", "x", EntityType.CATEGORY, null, "r", OCCURRED));
    assertThrows(NullPointerException.class, () -> new ContributionAuditEvent(
        1L, "a", "x", EntityType.CATEGORY, 1L, null, OCCURRED));
    assertThrows(NullPointerException.class, () -> new ContributionAuditEvent(
        1L, "a", "x", EntityType.CATEGORY, 1L, "r", null));
  }

  @Test
  void ensureDefaultsFillsOccurredAtOnly() throws Exception {
    ContributionAuditEvent bare = bare();
    assertNull(bare.getOccurredAt());
    invoke(bare, "ensureDefaults");
    assertNotNull(bare.getOccurredAt());

    ContributionAuditEvent saved = event();
    invoke(saved, "ensureDefaults");
    assertSame(OCCURRED, saved.getOccurredAt());
  }

  @Test
  void serializePayloadUsesSharedMapper() throws Exception {
    ObjectMapper mapper = new ObjectMapper();

    String json = ContributionAuditEvent.serializePayload(mapper, Map.of("action", "X"));

    assertTrue(json.contains("\"action\":\"X\""));
  }

  @Test
  void serializePayloadRejectsNullInputs() {
    ObjectMapper mapper = new ObjectMapper();

    assertThrows(NullPointerException.class,
        () -> ContributionAuditEvent.serializePayload(null, Map.of()));
    assertThrows(NullPointerException.class,
        () -> ContributionAuditEvent.serializePayload(mapper, null));
  }
}
