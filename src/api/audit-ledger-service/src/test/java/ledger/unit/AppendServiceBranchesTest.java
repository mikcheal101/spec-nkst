package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import ledger.config.ErrorHandler;
import ledger.domain.AuditEvent;
import ledger.domain.LedgerClock;
import ledger.repository.AuditEventRepository;
import ledger.service.AuditAppendService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

// Branch coverage for AuditAppendService commandFrom/restore/req fallbacks.
// Plain JUnit 5 + Mockito: no Spring context, no Docker.
class AppendServiceBranchesTest {

  private AuditEventRepository events;
  private AuditAppendService service;
  private final ObjectMapper mapper = new ObjectMapper();

  @BeforeEach
  void setUp() {
    events = mock(AuditEventRepository.class);
    service = new AuditAppendService(events, new LedgerClock());
    service.initializeChain();
  }

  private ObjectNode validBody() {
    ObjectNode body = mapper.createObjectNode();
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

  private void stubSavePassthrough() {
    when(events.findByIdempotencyKey(any())).thenReturn(Optional.empty());
    when(events.findByEventId(any())).thenReturn(Optional.empty());
    when(events.save(any(AuditEvent.class))).thenAnswer(inv -> inv.getArgument(0));
  }

  private AuditEvent appendAndCapture(ObjectNode body, String key, String subject) {
    stubSavePassthrough();
    service.append(body, key, subject);
    ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
    org.mockito.Mockito.verify(events).save(captor.capture());
    return captor.getValue();
  }

  private static String fieldOf(RunnableWithThrow call) {
    try {
      call.run();
      return "<no-throw>";
    } catch (ErrorHandler.ValidationFailedException ex) {
      return ex.fieldName();
    }
  }

  @FunctionalInterface
  private interface RunnableWithThrow {
    void run();
  }

  @Test
  void missingSourceServiceFallsBackToProducer() {
    ObjectNode body = validBody();
    body.remove("source_service");
    AuditEvent saved = appendAndCapture(body, "key-src", "auth-service");
    assertEquals("auth-service", saved.getSourceService());
  }

  @Test
  void missingActionFallsBackToEventType() {
    ObjectNode body = validBody();
    body.remove("action");
    AuditEvent saved = appendAndCapture(body, "key-act", "auth-service");
    assertEquals("AUTH_ATTEMPT", saved.getAction());
  }

  @Test
  void missingProducerFallsBackToSubject() {
    ObjectNode body = validBody();
    body.remove("producer");
    body.remove("source_service");
    AuditEvent saved = appendAndCapture(body, "key-prod", "fallback-svc");
    assertEquals("fallback-svc", saved.getProducerName());
    assertEquals("fallback-svc", saved.getSourceService());
  }

  @Test
  void missingEventTypeAndActionFailsOnAction() {
    ObjectNode body = validBody();
    body.remove("event_type");
    body.remove("action");
    assertEquals("eventType", fieldOf(() -> service.append(body, "key-et", "auth-service")));
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.append(body, "key-et", "auth-service"));
    ObjectNode blankAction = validBody();
    blankAction.put("action", "   ");
    assertEquals("action", fieldOf(() -> service.append(blankAction, "key-ba", "auth-service")));
  }

  @Test
  void payloadWithoutBeforeAndAfterUsesWholePayload() {
    ObjectNode body = validBody();
    ObjectNode payload = mapper.createObjectNode();
    payload.put("x", 1);
    body.set("payload", payload);
    AuditEvent saved = appendAndCapture(body, "key-pay", "auth-service");
    assertNull(saved.getBeforeJson());
    assertEquals(payload.toString(), saved.getAfterJson());
  }

  @Test
  void payloadWithBeforeAndAfterStoresBoth() {
    ObjectNode body = validBody();
    ObjectNode payload = mapper.createObjectNode();
    ObjectNode before = mapper.createObjectNode();
    before.put("old", 1);
    ObjectNode after = mapper.createObjectNode();
    after.put("new", 2);
    payload.set("before", before);
    payload.set("after", after);
    body.set("payload", payload);
    AuditEvent saved = appendAndCapture(body, "key-both", "auth-service");
    assertEquals(before.toString(), saved.getBeforeJson());
    assertEquals(after.toString(), saved.getAfterJson());
  }

  @Test
  void missingOrNullPayloadFails() {
    ObjectNode missing = validBody();
    missing.remove("payload");
    assertEquals("payload", fieldOf(() -> service.append(missing, "key-m", "auth-service")));
    ObjectNode nulled = validBody();
    nulled.set("payload", mapper.nullNode());
    assertEquals("payload", fieldOf(() -> service.append(nulled, "key-n", "auth-service")));
  }

  @Test
  void absentCorrelationIdGeneratesRandomUuid() {
    ObjectNode body = validBody();
    AuditEvent saved = appendAndCapture(body, "key-corr", "auth-service");
    assertNotNull(saved.getCorrelationId());
  }

  @Test
  void absentEventIdGeneratesRandomUuid() {
    ObjectNode body = validBody();
    AuditEvent saved = appendAndCapture(body, "key-eid", "auth-service");
    assertNotNull(saved.getEventId());
  }

  @Test
  void absentOptionalEnumsFailOnRequire() {
    ObjectNode noTarget = validBody();
    noTarget.remove("target_type");
    assertEquals("targetType", fieldOf(() -> service.append(noTarget, "key-t", "auth-service")));
    ObjectNode noCat = validBody();
    noCat.remove("category");
    assertEquals("category", fieldOf(() -> service.append(noCat, "key-c", "auth-service")));
    ObjectNode noOutcome = validBody();
    noOutcome.remove("outcome");
    assertEquals("outcome", fieldOf(() -> service.append(noOutcome, "key-o", "auth-service")));
  }

  @Test
  void blankActorFailsWhilePaddedActorIsTrimmed() {
    ObjectNode blank = validBody();
    blank.put("actor_id", "   ");
    assertEquals("actor_id", fieldOf(() -> service.append(blank, "key-b", "auth-service")));
    ObjectNode missing = validBody();
    missing.remove("actor_role");
    assertEquals("actor_role", fieldOf(() -> service.append(missing, "key-mr", "auth-service")));
    ObjectNode padded = validBody();
    padded.put("actor_id", "  user-1  ");
    AuditEvent saved = appendAndCapture(padded, "key-trim", "auth-service");
    assertEquals("user-1", saved.getActorId());
  }

  @Test
  void restoreAdoptsNonBlankFromGenesis() {
    assertEquals(AuditAppendService.GENESIS, service.lastHash());
    service.restore("abc123");
    assertEquals("abc123", service.lastHash());
  }

  @Test
  void restoreIgnoresNullAndBlank() {
    service.restore(null);
    assertEquals(AuditAppendService.GENESIS, service.lastHash());
    service.restore("   ");
    assertEquals(AuditAppendService.GENESIS, service.lastHash());
  }

  @Test
  void restoreIgnoredAfterHeadAdvances() {
    stubSavePassthrough();
    service.append(validBody(), "key-restore", "auth-service");
    String advanced = service.lastHash();
    assertTrue(!AuditAppendService.GENESIS.equals(advanced));
    service.restore("other-hash");
    assertEquals(advanced, service.lastHash());
  }
}
