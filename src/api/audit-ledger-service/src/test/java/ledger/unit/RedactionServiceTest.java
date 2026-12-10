package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import ledger.domain.RedactionService;
import org.junit.jupiter.api.Test;

// Unit test for recursive redaction (US3, FR-016, FR-018).
// It proves secrets redact to depth 20 with the [REDACTED] marker.
// It covers nested objects, arrays, depth bound, unreadable values.
class RedactionServiceTest {

  private static final String RAW_PASSWORD = "RAW-PW-1";

  private static final String RAW_TOKEN = "RAW-TOKEN-1";

  private static final String RAW_API_KEY = "RAW-KEY-1";

  private final ObjectMapper mapper = new ObjectMapper();

  @Test
  void markerConstantIsRedacted() {
    assertEquals("[REDACTED]", RedactionService.REDACTED);
  }

  @Test
  void maxDepthIsTwenty() {
    assertEquals(20, RedactionService.MAX_DEPTH);
  }

  @Test
  void flatSecretsRedacted() {
    ObjectNode root = mapper.createObjectNode();
    root.put("password", RAW_PASSWORD);
    root.put("token", RAW_TOKEN);
    root.put("apikey", RAW_API_KEY);

    JsonNode redacted = RedactionService.redact(root);

    assertEquals(RedactionService.REDACTED, redacted.get("password").asText());
    assertEquals(RedactionService.REDACTED, redacted.get("token").asText());
    assertEquals(RedactionService.REDACTED, redacted.get("apikey").asText());
  }

  @Test
  void nestedObjectsRedacted() {
    ObjectNode root = nestedPayload();

    JsonNode redacted = RedactionService.redact(root);

    assertEquals(RedactionService.REDACTED,
        redacted.path("credentials").path("password").asText());
    assertEquals(RedactionService.REDACTED,
        redacted.path("session").path("token").asText());
    assertEquals(RedactionService.REDACTED,
        redacted.path("session").path("nested").path("apikey").asText());
    assertEquals("alice", redacted.path("session").path("username").asText());
  }

  @Test
  void secretsInsideArraysRedacted() {
    ObjectNode root = mapper.createObjectNode();
    ObjectNode first = mapper.createObjectNode();
    first.put("password", RAW_PASSWORD);
    first.put("role", "admin");
    ObjectNode second = mapper.createObjectNode();
    second.put("token", RAW_TOKEN);
    root.putArray("events").add(first).add(second);

    JsonNode redacted = RedactionService.redact(root);

    assertEquals(RedactionService.REDACTED,
        redacted.path("events").path(0).path("password").asText());
    assertEquals("admin", redacted.path("events").path(0).path("role").asText());
    assertEquals(RedactionService.REDACTED,
        redacted.path("events").path(1).path("token").asText());
  }

  @Test
  void nameMatchIgnoresCase() {
    ObjectNode root = mapper.createObjectNode();
    root.put("Password", RAW_PASSWORD);
    root.put("TOKEN", RAW_TOKEN);
    root.put("ApiKey", RAW_API_KEY);
    root.put("API_KEY", RAW_API_KEY);

    JsonNode redacted = RedactionService.redact(root);

    assertEquals(RedactionService.REDACTED, redacted.get("Password").asText());
    assertEquals(RedactionService.REDACTED, redacted.get("TOKEN").asText());
    assertEquals(RedactionService.REDACTED, redacted.get("ApiKey").asText());
    assertEquals(RedactionService.REDACTED, redacted.get("API_KEY").asText());
  }

  @Test
  void patternMatchCoversSecretVariants() {
    ObjectNode root = mapper.createObjectNode();
    root.put("client_secret", RAW_PASSWORD);
    root.put("access_token", RAW_TOKEN);
    root.put("refresh_token", RAW_TOKEN);
    root.put("passwd", RAW_PASSWORD);

    JsonNode redacted = RedactionService.redact(root);

    assertEquals(RedactionService.REDACTED, redacted.get("client_secret").asText());
    assertEquals(RedactionService.REDACTED, redacted.get("access_token").asText());
    assertEquals(RedactionService.REDACTED, redacted.get("refresh_token").asText());
    assertEquals(RedactionService.REDACTED, redacted.get("passwd").asText());
  }

  @Test
  void nonSecretFieldsStayIntact() {
    ObjectNode root = mapper.createObjectNode();
    root.put("username", "alice");
    root.put("church_id", 7);
    root.put("action", "ROLE_UPDATE");

    JsonNode redacted = RedactionService.redact(root);

    assertEquals("alice", redacted.get("username").asText());
    assertEquals(7, redacted.get("church_id").asInt());
    assertEquals("ROLE_UPDATE", redacted.get("action").asText());
  }

  @Test
  void objectValuedSecretReplacedWithMarker() {
    ObjectNode secretObject = mapper.createObjectNode();
    secretObject.put("nested", "x");
    ObjectNode root = mapper.createObjectNode();
    root.set("password", secretObject);

    JsonNode redacted = RedactionService.redact(root);

    assertTrue(redacted.get("password").isTextual());
    assertEquals(RedactionService.REDACTED, redacted.get("password").asText());
  }

  @Test
  void binarySecretValueReplacedWithMarker() {
    ObjectNode root = mapper.createObjectNode();
    root.set("apiKey", mapper.getNodeFactory().binaryNode(new byte[] {1, 2, 3}));

    JsonNode redacted = RedactionService.redact(root);

    assertTrue(redacted.get("apiKey").isTextual());
    assertEquals(RedactionService.REDACTED, redacted.get("apiKey").asText());
  }

  @Test
  void secretWithinBoundRedacted() {
    ObjectNode root = mapper.createObjectNode();
    ObjectNode current = root;
    for (int depth = 0; depth < 10; depth++) {
      ObjectNode child = mapper.createObjectNode();
      current.set("child", child);
      current = child;
    }
    current.put("password", RAW_PASSWORD);

    JsonNode redacted = RedactionService.redact(root);

    JsonNode leaf = redacted;
    for (int depth = 0; depth < 10; depth++) {
      leaf = leaf.path("child");
    }
    assertEquals(RedactionService.REDACTED, leaf.path("password").asText());
  }

  @Test
  void depthBoundStopsHostileNesting() {
    ObjectNode root = mapper.createObjectNode();
    root.put("password", RAW_PASSWORD);
    ObjectNode current = root;
    for (int depth = 0; depth < 30; depth++) {
      ObjectNode child = mapper.createObjectNode();
      child.put("level", depth);
      current.set("child", child);
      current = child;
    }

    JsonNode redacted = assertDoesNotThrow(() -> RedactionService.redact(root));

    assertNotNull(redacted);
    assertEquals(RedactionService.REDACTED, redacted.get("password").asText());
  }

  @Test
  void nullAndEmptyHandled() {
    assertNull(RedactionService.redact(null));

    JsonNode redacted = RedactionService.redact(mapper.createObjectNode());

    assertNotNull(redacted);
    assertTrue(redacted.isObject());
    assertEquals(0, redacted.size());
  }

  @Test
  void serializedOutputHoldsZeroRawSecrets() throws Exception {
    JsonNode redacted = RedactionService.redact(nestedPayload());

    String out = mapper.writeValueAsString(redacted);

    assertTrue(out.contains(RedactionService.REDACTED));
    assertFalse(out.contains(RAW_PASSWORD));
    assertFalse(out.contains(RAW_TOKEN));
    assertFalse(out.contains(RAW_API_KEY));
  }

  private ObjectNode nestedPayload() {
    ObjectNode credentials = mapper.createObjectNode();
    credentials.put("password", RAW_PASSWORD);
    ObjectNode nested = mapper.createObjectNode();
    nested.put("apikey", RAW_API_KEY);
    ObjectNode session = mapper.createObjectNode();
    session.put("token", RAW_TOKEN);
    session.put("username", "alice");
    session.set("nested", nested);
    ObjectNode root = mapper.createObjectNode();
    root.set("credentials", credentials);
    root.set("session", session);
    return root;
  }
}
