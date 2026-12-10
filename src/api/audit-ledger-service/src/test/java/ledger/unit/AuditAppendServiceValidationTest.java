package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import ledger.config.ErrorHandler;
import ledger.domain.AuditEvent;
import ledger.domain.LedgerClock;
import ledger.repository.AuditEventRepository;
import ledger.service.AuditAppendService;
import ledger.service.AuditAppendService.AppendCommand;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

// Validation unit test for AuditAppendService (021-audit-log-ledger).
// Plain JUnit 5 + Mockito: no Spring context, no Docker.
class AuditAppendServiceValidationTest {

  private AuditEventRepository events;
  private AuditAppendService service;
  private final ObjectMapper mapper = new ObjectMapper();

  private static final UUID EVENT_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
  private static final UUID CORR_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");

  @BeforeEach
  void setUp() {
    events = mock(AuditEventRepository.class);
    service = new AuditAppendService(events, new LedgerClock());
    service.initializeChain();
  }

  private static AppendCommand validCommand() {
    return new AppendCommand(EVENT_ID, 7L, "auth-service", "AUTH_ATTEMPT",
        "user-1", "admin", "church:7", AuditEvent.TargetType.MEMBER, "m-1",
        AuditEvent.Category.AUTH, "AUTH_ATTEMPT", "auth-service", CORR_ID,
        AuditEvent.Outcome.SUCCESS, Instant.parse("2026-01-01T00:00:00Z"), 1,
        "key-1", null, "{\"ok\":true}");
  }

  private ObjectNode validBody() {
    ObjectNode body = mapper.createObjectNode();
    body.put("event_id", EVENT_ID.toString());
    body.put("church_id", 7);
    body.put("producer", "auth-service");
    body.put("event_type", "AUTH_ATTEMPT");
    body.put("actor_id", "user-1");
    body.put("actor_role", "admin");
    body.put("actor_scope", "church:7");
    body.put("target_type", "MEMBER");
    body.put("target_id", "m-1");
    body.put("category", "AUTH");
    body.put("action", "AUTH_ATTEMPT");
    body.put("source_service", "auth-service");
    body.put("correlation_id", CORR_ID.toString());
    body.put("outcome", "SUCCESS");
    body.put("occurred_at", "2026-01-01T00:00:00Z");
    body.put("event_schema_version", 1);
    ObjectNode payload = mapper.createObjectNode();
    ObjectNode after = mapper.createObjectNode();
    after.put("ok", true);
    payload.set("after", after);
    body.set("payload", payload);
    return body;
  }

  // One-field override on the valid command; unknown field returns base as-is.
  @SuppressWarnings("unchecked")
  private static AppendCommand copy(AppendCommand b, String field, Object value) {
    return new AppendCommand(
        field.equals("eventId") ? (UUID) value : b.eventId(),
        field.equals("church") ? (Long) value : b.churchId(),
        field.equals("producer") ? (String) value : b.producerName(),
        field.equals("eventType") ? (String) value : b.eventType(),
        field.equals("actorId") ? (String) value : b.actorId(),
        field.equals("actorRole") ? (String) value : b.actorRole(),
        field.equals("actorScope") ? (String) value : b.actorScope(),
        field.equals("targetType") ? (AuditEvent.TargetType) value : b.targetType(),
        field.equals("targetId") ? (String) value : b.targetId(),
        field.equals("category") ? (AuditEvent.Category) value : b.category(),
        field.equals("action") ? (String) value : b.action(),
        field.equals("source") ? (String) value : b.sourceService(),
        field.equals("corr") ? (UUID) value : b.correlationId(),
        field.equals("outcome") ? (AuditEvent.Outcome) value : b.outcome(),
        field.equals("occurred") ? (Instant) value : b.occurredAt(),
        field.equals("version") ? (Integer) value : b.schemaVersion(),
        field.equals("key") ? (String) value : b.idempotencyKey(),
        b.beforeJson(), b.afterJson());
  }

  private static String fieldOf(AppendCommand cmd) {
    try {
      new AuditAppendService(mock(AuditEventRepository.class), new LedgerClock()).append(cmd);
      return "<no-throw>";
    } catch (ErrorHandler.ValidationFailedException ex) {
      return ex.fieldName();
    }
  }

  @Test
  void nullRequestThrows() {
    assertEquals("request", fieldOf(null));
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.append((AppendCommand) null));
  }

  @Test
  void missingChurchThrows() {
    assertEquals("churchId", fieldOf(copy(validCommand(), "church", null)));
  }

  @Test
  void blankProducerThrows() {
    assertEquals("producer", fieldOf(copy(validCommand(), "producer", null)));
    assertEquals("producer", fieldOf(copy(validCommand(), "producer", "")));
    assertEquals("producer", fieldOf(copy(validCommand(), "producer", "   ")));
  }

  @Test
  void blankEventTypeThrows() {
    assertEquals("eventType", fieldOf(copy(validCommand(), "eventType", "")));
    assertEquals("eventType", fieldOf(copy(validCommand(), "eventType", "  ")));
  }

  @Test
  void missingActorFieldsThrow() {
    assertEquals("actorId", fieldOf(copy(validCommand(), "actorId", null)));
    assertEquals("actorId", fieldOf(copy(validCommand(), "actorId", "  ")));
    assertEquals("actorRole", fieldOf(copy(validCommand(), "actorRole", null)));
    assertEquals("actorRole", fieldOf(copy(validCommand(), "actorRole", "")));
    assertEquals("actorScope", fieldOf(copy(validCommand(), "actorScope", null)));
    assertEquals("actorScope", fieldOf(copy(validCommand(), "actorScope", " ")));
  }

  @Test
  void missingTargetThrows() {
    assertEquals("targetType", fieldOf(copy(validCommand(), "targetType", null)));
    assertEquals("targetId", fieldOf(copy(validCommand(), "targetId", null)));
    assertEquals("targetId", fieldOf(copy(validCommand(), "targetId", "  ")));
  }

  @Test
  void missingCategoryActionSourceThrow() {
    assertEquals("category", fieldOf(copy(validCommand(), "category", null)));
    assertEquals("action", fieldOf(copy(validCommand(), "action", null)));
    assertEquals("action", fieldOf(copy(validCommand(), "action", " ")));
    assertEquals("sourceService", fieldOf(copy(validCommand(), "source", null)));
    assertEquals("sourceService", fieldOf(copy(validCommand(), "source", "  ")));
  }

  @Test
  void missingTailFieldsThrow() {
    assertEquals("correlationId", fieldOf(copy(validCommand(), "corr", null)));
    assertEquals("outcome", fieldOf(copy(validCommand(), "outcome", null)));
    assertEquals("occurredAt", fieldOf(copy(validCommand(), "occurred", null)));
    assertEquals("schemaVersion", fieldOf(copy(validCommand(), "version", null)));
    assertEquals("idempotencyKey", fieldOf(copy(validCommand(), "key", null)));
    assertEquals("idempotencyKey", fieldOf(copy(validCommand(), "key", "")));
    assertEquals("idempotencyKey", fieldOf(copy(validCommand(), "key", "   ")));
  }

  @Test
  void malformedEventIdMapsTo400() {
    ObjectNode body = validBody();
    body.put("event_id", "not-a-uuid");
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.append(body, "key-1", "auth-service"));
  }

  @Test
  void malformedCorrelationIdMapsTo400() {
    ObjectNode body = validBody();
    body.put("correlation_id", "nope");
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.append(body, "key-1", "auth-service"));
  }

  @Test
  void malformedEventTypeMapsTo400() {
    ObjectNode missing = validBody();
    missing.remove("event_type");
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.append(missing, "key-1", "auth-service"));
    ObjectNode blank = validBody();
    blank.put("event_type", "   ");
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.append(blank, "key-1", "auth-service"));
  }

  @Test
  void malformedOutcomeMapsTo400() {
    ObjectNode body = validBody();
    body.put("outcome", "NOPE");
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.append(body, "key-1", "auth-service"));
  }

  @Test
  void malformedInstantMapsTo400() {
    ObjectNode body = validBody();
    body.put("occurred_at", "not-a-time");
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.append(body, "key-1", "auth-service"));
  }

  @Test
  void malformedEnumAndMissingActorMapTo400() {
    ObjectNode badTarget = validBody();
    badTarget.put("target_type", "NOPE");
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.append(badTarget, "key-1", "auth-service"));
    ObjectNode noActor = validBody();
    noActor.remove("actor_id");
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.append(noActor, "key-1", "auth-service"));
  }

  @Test
  void duplicateEventIdThrowsConflict() {
    AppendCommand cmd = validCommand();
    AuditEvent clash = new AuditEvent(cmd.eventId(), Instant.now(), cmd.occurredAt(),
        cmd.churchId(), cmd.producerName(), cmd.eventType(), cmd.actorId(),
        cmd.actorRole(), cmd.actorScope(), cmd.targetType(), cmd.targetId(),
        cmd.category(), cmd.action(), cmd.sourceService(), cmd.correlationId(),
        cmd.outcome(), cmd.schemaVersion(), "other-key", null, null, "p", "h");
    when(events.findByIdempotencyKey(cmd.idempotencyKey())).thenReturn(Optional.empty());
    when(events.findByEventId(cmd.eventId())).thenReturn(Optional.of(clash));
    assertThrows(ErrorHandler.EventIdConflictException.class, () -> service.append(cmd));
  }

  @Test
  void duplicateKeyReturnsOriginalUnchanged() {
    AppendCommand cmd = validCommand();
    AuditEvent original = new AuditEvent(cmd.eventId(), Instant.now(), cmd.occurredAt(),
        cmd.churchId(), cmd.producerName(), cmd.eventType(), cmd.actorId(),
        cmd.actorRole(), cmd.actorScope(), cmd.targetType(), cmd.targetId(),
        cmd.category(), cmd.action(), cmd.sourceService(), cmd.correlationId(),
        cmd.outcome(), cmd.schemaVersion(), cmd.idempotencyKey().trim(),
        cmd.beforeJson(), cmd.afterJson(), "prior", "hash");
    when(events.findByIdempotencyKey(cmd.idempotencyKey())).thenReturn(Optional.of(original));
    AuditAppendService.AppendResult result = service.append(cmd);
    assertFalse(result.created());
    assertSame(original, result.event());
    verify(events, never()).save(any(AuditEvent.class));
  }

  @Test
  void nullBodyThrows() {
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.append(null, "key-1", "auth-service"));
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.append(mapper.nullNode(), "key-1", "auth-service"));
  }

  @Test
  void blankKeyThrows() {
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.append(validBody(), null, "auth-service"));
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.append(validBody(), "", "auth-service"));
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.append(validBody(), "   ", "auth-service"));
  }
}
