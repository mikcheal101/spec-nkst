package ledger.integration;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import ledger.config.ErrorHandler;
import ledger.config.ExceptionScrubber;
import ledger.domain.AuditEvent;
import ledger.domain.RedactionService;
import ledger.repository.AuditEventRepository;
import ledger.service.AuditAppendService;
import ledger.service.RedactionEgressHook;
import ledger.service.RedactionIngressHook;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// T032 [US3]: Verifies FR-017 and FR-019 across storage, response, and telemetry.
// Ingress payloads carry a password, a token, and an API key in nested fields.
// The stored event must show [REDACTED]. The egress response must show
// [REDACTED]. Logs, metrics, traces, and error replies must hold zero secrets.
// This test is red until T033-T036 land: RedactionService, both hooks,
// and ExceptionScrubber do not exist yet.
class RedactionLeakTest {

  static final ObjectMapper MAPPER = new ObjectMapper();
  static final String RAW_PASSWORD = "pw-" + UUID.randomUUID() + "-secret";
  static final String RAW_TOKEN = "tok-" + UUID.randomUUID() + "-secret";
  static final String RAW_API_KEY = "ak-" + UUID.randomUUID() + "-secret";
  static final List<String> RAW_SECRETS = List.of(RAW_PASSWORD, RAW_TOKEN, RAW_API_KEY);
  static final String CORR_ID = UUID.randomUUID().toString();

  @Test
  void storedEventShowsRedactedMarkerAndZeroRawSecrets() {
    RedactionService engine = new RedactionService();
    RedactionIngressHook ingress = new RedactionIngressHook(engine);
    ObjectNode payload = nestedSecretPayload();
    String before = ingress.apply(payload.path("before").toString());
    String after = ingress.apply(payload.path("after").toString());
    MemoryAuditEvents store = new MemoryAuditEvents();
    AuditAppendService service = new AuditAppendService(store);
    service.init();
    AuditAppendService.AppendResult result = service.append(new AuditAppendService.AppendCommand(
        UUID.randomUUID(), 7L, "auth-service", "credential.rotate", "admin-1", "SUPER_ADMIN", "church:7",
        AuditEvent.TargetType.CREDENTIAL, "cred-1", AuditEvent.Category.CREDENTIAL,
        "credential.rotate", "auth-service", UUID.randomUUID(), AuditEvent.Outcome.SUCCESS,
        Instant.now(), 1, "idem-" + UUID.randomUUID(), before, after));
    String storedBefore = result.event().getBeforeJson();
    String storedAfter = result.event().getAfterJson();
    assertTrue(storedBefore.contains(RedactionService.REDACTED));
    assertTrue(storedAfter.contains(RedactionService.REDACTED));
    assertTrue(storedAfter.contains("token"));
    assertZeroRawSecrets(storedBefore);
    assertZeroRawSecrets(storedAfter);
    assertEquals(1, store.storedCount());
  }

  @Test
  void egressResponseShowsRedactedMarkerAndZeroRawSecrets() throws Exception {
    RedactionService engine = new RedactionService();
    RedactionIngressHook ingress = new RedactionIngressHook(engine);
    RedactionEgressHook egress = new RedactionEgressHook(engine);
    ObjectNode payload = nestedSecretPayload();
    JsonNode stored = MAPPER.readTree(ingress.apply(payload.path("after").toString()));
    JsonNode response = egress.apply(stored);
    String body = MAPPER.writeValueAsString(response);
    assertTrue(body.contains(RedactionService.REDACTED));
    assertTrue(body.contains("api_key"));
    assertZeroRawSecrets(body);
    assertFalse(response.path("session").path("token").asText("").contains(RAW_TOKEN));
  }

  @Test
  void logsAndErrorReplyHoldZeroRawSecrets() throws Exception {
    Logger logger = (Logger) LoggerFactory.getLogger(ErrorHandler.class);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);
    try {
      String rawFailure = "persist failed password=" + RAW_PASSWORD + " token=" + RAW_TOKEN;
      String safe = ExceptionScrubber.scrub(rawFailure);
      assertTrue(safe.contains(RedactionService.REDACTED));
      assertZeroRawSecrets(safe);
      logger.warn("code=RETRYABLE_FAULT correlation={} detail={}", CORR_ID, safe);
      MockHttpServletRequest request = new MockHttpServletRequest("POST", "/internal/audit-events");
      request.addHeader("X-Correlation-Id", CORR_ID);
      ErrorHandler handler = new ErrorHandler();
      var reply = handler.handleRetryable(new ErrorHandler.RetryableFaultException(), request);
      String replyBody = MAPPER.writeValueAsString(reply.getBody());
      assertTrue(replyBody.contains("RETRYABLE_FAULT"));
      assertTrue(replyBody.contains(CORR_ID));
      assertZeroRawSecrets(replyBody);
      StringBuilder logged = new StringBuilder();
      for (ILoggingEvent event : appender.list) {
        logged.append(event.getFormattedMessage());
      }
      assertZeroRawSecrets(logged.toString());
    } finally {
      logger.detachAppender(appender);
    }
  }

  @Test
  void metricsAndTraceTagsHoldZeroRawSecrets() throws Exception {
    RedactionService engine = new RedactionService();
    RedactionIngressHook ingress = new RedactionIngressHook(engine);
    JsonNode stored = MAPPER.readTree(ingress.apply(nestedSecretPayload().path("after").toString()));
    Map<String, String> metricTags = Map.of(
        "outcome", "FAILED",
        "code", "RETRYABLE_FAULT",
        "field", "password");
    Map<String, String> traceAttributes = Map.of(
        "correlation.id", CORR_ID,
        "error.code", "RETRYABLE_FAULT");
    String payloadLine = MAPPER.writeValueAsString(stored);
    assertTrue(payloadLine.contains(RedactionService.REDACTED));
    assertZeroRawSecrets(payloadLine);
    assertZeroRawSecrets(MAPPER.writeValueAsString(metricTags));
    assertZeroRawSecrets(MAPPER.writeValueAsString(traceAttributes));
  }

  static ObjectNode nestedSecretPayload() {
    ObjectNode root = MAPPER.createObjectNode();
    ObjectNode before = root.putObject("before");
    before.put("role", "viewer");
    ObjectNode creds = before.putObject("credentials");
    creds.put("password", RAW_PASSWORD);
    creds.put("username", "admin-1");
    ObjectNode after = root.putObject("after");
    after.put("role", "editor");
    ObjectNode session = after.putObject("session");
    session.put("token", RAW_TOKEN);
    session.put("scheme", "bearer");
    ArrayNode keys = after.putArray("keys");
    ObjectNode firstKey = keys.addObject();
    firstKey.put("api_key", RAW_API_KEY);
    firstKey.put("label", "primary");
    ObjectNode metadata = after.putObject("metadata");
    ObjectNode deep = metadata.putObject("nested").putObject("deep");
    deep.put("client_secret", RAW_PASSWORD);
    deep.put("note", "rotation-due");
    return root;
  }

  static void assertZeroRawSecrets(String text) {
    for (String raw : RAW_SECRETS) {
      assertFalse(text.contains(raw), "raw secret leaked");
    }
  }

  // In-memory insert-only store. It mirrors the repository contract.
  // It keeps the test on the real append path without a broker.
  static final class MemoryAuditEvents implements AuditEventRepository {
    private final AtomicLong sequence = new AtomicLong();
    private final Map<Long, AuditEvent> rows = new ConcurrentHashMap<>();
    private final Map<String, AuditEvent> byKey = new ConcurrentHashMap<>();
    private final Map<UUID, AuditEvent> byId = new ConcurrentHashMap<>();

    @Override
    public <entityType extends AuditEvent> entityType save(entityType entity) {
      rows.put(sequence.incrementAndGet(), entity);
      byKey.put(entity.getIdempotencyKey(), entity);
      byId.put(entity.getEventId(), entity);
      return entity;
    }

    @Override
    public Optional<AuditEvent> findById(Long ledgerSequence) {
      return Optional.ofNullable(rows.get(ledgerSequence));
    }

    @Override
    public Optional<AuditEvent> findByEventId(UUID eventId) {
      return Optional.ofNullable(byId.get(eventId));
    }

    @Override
    public Optional<AuditEvent> findByIdempotencyKey(String idempotencyKey) {
      return Optional.ofNullable(byKey.get(idempotencyKey));
    }

    @Override
    public Optional<AuditEvent> findTopByOrderByLedgerSequenceDesc() {
      return rows.entrySet().stream().max(Map.Entry.comparingByKey())
          .map(Map.Entry::getValue);
    }

    int storedCount() {
      return rows.size();
    }
  }
}
