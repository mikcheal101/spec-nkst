package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;
import ledger.domain.AuditEvent;
import ledger.domain.RedactionService;
import ledger.service.RedactionEgressHook;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

// Egress redaction for embedded JSON blobs (M2) and credential names (L1).
// No Spring context, no Docker: hooks and events are plain objects.
class EgressBlobRedactionTest {

  private static final String RAW_PASSWORD = "blob-pw-9zq";

  private static final String RAW_TOKEN = "blob-token-4wm";

  private static final String RAW_CREDENTIAL = "plain-unshaped-cred-7kd";

  private final ObjectMapper mapper = new ObjectMapper();

  private final RedactionEgressHook hook =
      new RedactionEgressHook(new RedactionService(), mapper);

  @Test
  void egressRedactsPasswordHiddenInBeforeJsonBlob() throws Exception {
    ObjectNode payload = mapper.createObjectNode();
    payload.put("password", RAW_PASSWORD);
    payload.put("actor", "alice");
    AuditEvent event = event(mapper.writeValueAsString(payload), "{}");

    JsonNode out = hook.fromEvent(event);

    String served = mapper.writeValueAsString(out);
    assertTrue(served.contains(RedactionService.REDACTED));
    assertFalse(served.contains(RAW_PASSWORD));
    assertTrue(served.contains("alice"));
    assertTrue(out.path("beforeJson").isTextual());
  }

  @Test
  void egressRedactsTokenHiddenInAfterJsonBlob() throws Exception {
    ObjectNode payload = mapper.createObjectNode();
    payload.put("token", RAW_TOKEN);
    AuditEvent event = event("{}", mapper.writeValueAsString(payload));

    JsonNode out = hook.fromEvent(event);

    String served = mapper.writeValueAsString(out);
    assertFalse(served.contains(RAW_TOKEN));
    assertTrue(served.contains(RedactionService.REDACTED));
  }

  @Test
  void scalarCredentialFieldRedacted() {
    ObjectNode root = mapper.createObjectNode();
    root.put("credential", RAW_CREDENTIAL);
    root.put("username", "alice");

    JsonNode redacted = RedactionService.redact(root);

    assertTrue(RedactionService.isSensitiveName("credential"));
    assertEquals(RedactionService.REDACTED, redacted.get("credential").asText());
    assertEquals("alice", redacted.get("username").asText());
  }

  @Test
  void credentialContainerRedactedWholesale() {
    ObjectNode credentials = mapper.createObjectNode();
    credentials.put("password", RAW_PASSWORD);
    credentials.put("username", "alice");
    ObjectNode root = mapper.createObjectNode();
    root.set("credentials", credentials);

    JsonNode redacted = RedactionService.redact(root);

    assertTrue(redacted.get("credentials").isTextual());
    assertEquals(RedactionService.REDACTED, redacted.get("credentials").asText());
  }

  @Test
  void alreadyRedactedMarkerSurvivesEgress() throws Exception {
    ObjectNode payload = mapper.createObjectNode();
    payload.put("password", RedactionService.REDACTED);
    AuditEvent event = event(
        mapper.writeValueAsString(payload),
        mapper.writeValueAsString(mapper.createObjectNode()));

    JsonNode out = hook.fromEvent(event);

    String served = mapper.writeValueAsString(out);
    assertTrue(served.contains(RedactionService.REDACTED));
    assertFalse(served.contains(RAW_PASSWORD));
  }

  @Test
  void plainTextStatePassesThroughUnchanged() throws Exception {
    AuditEvent event = event("no-json-here", "42");

    JsonNode out = hook.fromEvent(event);

    assertEquals("no-json-here", out.path("beforeJson").asText());
    assertEquals("42", out.path("afterJson").asText());
  }

  private AuditEvent event(String beforeJson, String afterJson) {
    Instant at = Instant.parse("2026-12-09T10:00:00Z");
    UUID id = UUID.randomUUID();
    return new AuditEvent(id, at, at, 7L, "member-service", "AUTH_ATTEMPT",
        "actor-1", "CHURCH_ADMIN", "CHURCH:7",
        AuditEvent.TargetType.MEMBER, "member-1", AuditEvent.Category.SECURITY, "AUTH_ATTEMPT",
        "member-service", id, AuditEvent.Outcome.SUCCESS, 1, "key-" + id,
        beforeJson, afterJson, "prior", "hash");
  }
}
