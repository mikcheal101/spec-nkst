package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ledger.config.ErrorHandler;
import ledger.domain.AuditEvent;
import ledger.domain.FallbackRecord;
import ledger.domain.RedactionService;
import ledger.messaging.OutboxRelay;
import ledger.service.AuditReadGuard;
import ledger.service.AuditReadPresenter;
import ledger.service.IntegrityVerifier;
import ledger.service.IntegrityVerifier.Status;
import ledger.service.IntegrityVerifier.VerificationResult;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

// Closes the remaining JaCoCo branch gaps for 021-audit-log-ledger.
// Each test below hits one missed arm only. No Spring, no Docker.
@SuppressWarnings("unchecked")
class MiscBranchesTest {

  private static final String GENESIS = "GENESIS";

  private final ObjectMapper mapper = new ObjectMapper();

  @Test
  void scrubNullJavaValueReturnsNullNode() throws Exception {
    Method scrub = RedactionService.class.getDeclaredMethod(
        "scrubValue", String.class, JsonNode.class, int.class);
    scrub.setAccessible(true);

    JsonNode out = (JsonNode) scrub.invoke(null, null, null, 0);

    assertTrue(out.isNull());
  }

  @Test
  void scrubBinaryWithPlainNameReturnsMarker() {
    ObjectNode root = mapper.createObjectNode();
    root.set("blob", mapper.getNodeFactory().binaryNode(new byte[] {1, 2, 3}));

    JsonNode redacted = RedactionService.redact(root);

    assertEquals(RedactionService.REDACTED, redacted.path("blob").asText());
  }

  @Test
  void scrubPojoWithPlainNameReturnsMarker() {
    ObjectNode root = mapper.createObjectNode();
    root.set("payload", mapper.getNodeFactory().pojoNode(new Object()));

    JsonNode redacted = RedactionService.redact(root);

    assertEquals(RedactionService.REDACTED, redacted.path("payload").asText());
  }

  @Test
  void ensureDefaultsKeepsExistingBufferId() throws Exception {
    UUID id = UUID.randomUUID();
    FallbackRecord rec = new FallbackRecord(id, "idem-misc", "{}", 1L, null, null);
    Method ensureDefaults = FallbackRecord.class.getDeclaredMethod("ensureDefaults");
    ensureDefaults.setAccessible(true);

    ensureDefaults.invoke(rec);

    assertEquals(id, rec.getBufferId());
  }

  @Test
  void requestedChurchSkipsBlankAndFallsBack() {
    Map<String, String> query = new HashMap<>();
    query.put("church_id", "   ");
    query.put("churchId", "9");

    assertEquals("9", AuditReadGuard.requestedChurch(query));
    assertEquals("5", AuditReadGuard.requestedChurch(Map.of("church", "5")));
    assertNull(AuditReadGuard.requestedChurch(Map.of()));
  }

  @Test
  void eventUuidBlankDenied() {
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> AuditReadGuard.eventUuid("   "));
  }

  @Test
  void leadingUppercaseKeyHasNoLeadingUnderscore() {
    AuditReadPresenter presenter = new AuditReadPresenter(mapper);
    ObjectNode root = mapper.createObjectNode();
    root.put("EventId", "e-9");

    JsonNode out = presenter.snakeCase(root);

    assertEquals("e-9", out.path("event_id").asText());
    assertTrue(out.path("_event_id").isMissingNode());
  }

  @Test
  void sequenceGapWithIntactHashesFailsAtSecond() throws Exception {
    UUID firstId = UUID.randomUUID();
    UUID secondId = UUID.randomUUID();
    String firstHash = IntegrityVerifier.chainHash(
        GENESIS, event(firstId, "{\"seq\":1}", GENESIS, null));
    AuditEvent first = event(firstId, "{\"seq\":1}", GENESIS, firstHash);
    sequence(first, 1L);
    String secondHash = IntegrityVerifier.chainHash(
        firstHash, event(secondId, "{\"seq\":2}", firstHash, null));
    AuditEvent second = event(secondId, "{\"seq\":2}", firstHash, secondHash);
    sequence(second, 3L);

    VerificationResult result =
        new IntegrityVerifier().verifyRange(List.of(first, second));

    assertFalse(result.passed());
    assertEquals(Status.FAIL, result.status());
    assertEquals(secondId, result.firstFailedEventId());
    assertEquals(Long.valueOf(1L), result.fromSequence());
    assertEquals(Long.valueOf(3L), result.toSequence());
  }

  @Test
  void publishAfterCommitDefersUntilCommit() {
    KafkaTemplate<String, String> signals = mock(KafkaTemplate.class);
    OutboxRelay relay = new OutboxRelay(signals);
    TransactionSynchronizationManager.initSynchronization();
    try {
      relay.publishAfterCommit("key-tx", "corr-tx");

      verifyNoInteractions(signals);
      for (TransactionSynchronization sync
          : TransactionSynchronizationManager.getSynchronizations()) {
        sync.afterCommit();
      }

      verify(signals, times(1)).send(
          eq("audit-ledger-replay-signal"), eq("key-tx"), eq("corr-tx"));
    } finally {
      TransactionSynchronizationManager.clearSynchronization();
    }
  }

  private static void sequence(AuditEvent stored, long value) throws Exception {
    Field seq = AuditEvent.class.getDeclaredField("ledgerSequence");
    seq.setAccessible(true);
    seq.set(stored, value);
  }

  private static AuditEvent event(UUID id, String payload, String prior, String hash) {
    Instant at = Instant.parse("2026-12-09T10:00:00Z");
    return new AuditEvent(id, at, at, 7L, "member-service", "AUTH_ATTEMPT",
        "actor-1", "CHURCH_ADMIN", "CHURCH:7",
        AuditEvent.TargetType.MEMBER, "member-1", AuditEvent.Category.SECURITY, "AUTH_ATTEMPT",
        "member-service", id, AuditEvent.Outcome.SUCCESS, 1, "key-" + id,
        "{}", payload, prior, hash);
  }
}
