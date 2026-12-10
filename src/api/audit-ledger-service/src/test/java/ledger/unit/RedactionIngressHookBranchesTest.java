package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import ledger.config.ErrorHandler;
import ledger.domain.AuditEvent;
import ledger.domain.RedactionService;
import ledger.service.AuditAppendService;
import ledger.service.RedactionIngressHook;
import org.junit.jupiter.api.Test;

// Branch-gap closure for RedactionIngressHook (021 audit-ledger).
// Part 1 drives every public entry point: null raw, blank/unparseable
// marker JSON, null/NullNode body guards, scalar/missing bodies, and the
// AppendCommand rebuild path. Part 2 reaches the defense-in-depth swaps in
// scrubObject/scrubArray/isUnreadable via reflection: with the real
// RedactionService, nested binary/pojo values and over-deep containers are
// already markered before the hook runs, so those hook branches are only
// exercisable by direct invocation.
class RedactionIngressHookBranchesTest {

  private static final ObjectMapper MAPPER = new ObjectMapper();
  private static final String MARKER_JSON = "\"" + RedactionService.REDACTED + "\"";
  private static final String RAW = "pw-secret-1";

  private final RedactionIngressHook hook = new RedactionIngressHook(new RedactionService());

  @Test
  void singleArgConstructorWiresDefaultMapper() {
    assertTrue(hook.redactRaw("{\"a\":1}").contains("a"));
  }

  @Test
  void twoArgConstructorAcceptsCollaborators() {
    RedactionIngressHook wired = new RedactionIngressHook(new RedactionService(), MAPPER);
    assertTrue(wired.redactRaw("{\"a\":1}").contains("a"));
  }

  @Test
  void twoArgConstructorRejectsNullRedaction() {
    assertThrows(NullPointerException.class, () -> new RedactionIngressHook(null, MAPPER));
  }

  @Test
  void twoArgConstructorRejectsNullMapper() {
    assertThrows(NullPointerException.class,
        () -> new RedactionIngressHook(new RedactionService(), null));
  }

  @Test
  void applyStringRedactsSecrets() {
    String out = hook.apply("{\"password\":\"" + RAW + "\",\"role\":\"viewer\"}");
    assertTrue(out.contains(RedactionService.REDACTED));
    assertFalse(out.contains(RAW));
  }

  @Test
  void redactBodyRejectsNull() {
    assertThrows(ErrorHandler.ValidationFailedException.class, () -> hook.redactBody(null));
  }

  @Test
  void redactBodyRejectsNullNode() {
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> hook.redactBody(MAPPER.nullNode()));
  }

  @Test
  void redactBodyRedactsObjectWithoutMutatingInput() {
    ObjectNode body = MAPPER.createObjectNode();
    body.put("password", RAW);
    body.put("username", "alice");
    JsonNode out = hook.redactBody(body);
    assertEquals(RedactionService.REDACTED, out.path("password").asText());
    assertEquals("alice", out.path("username").asText());
    assertEquals(RAW, body.get("password").asText());
  }

  @Test
  void redactBodyRedactsArrayItems() {
    ArrayNode body = MAPPER.createArrayNode();
    ObjectNode item = MAPPER.createObjectNode();
    item.put("token", RAW);
    item.put("label", "primary");
    body.add(item);
    JsonNode out = hook.redactBody(body);
    assertEquals(RedactionService.REDACTED, out.path(0).path("token").asText());
    assertEquals("primary", out.path(0).path("label").asText());
  }

  @Test
  void redactBodyPassesTopLevelScalarThrough() {
    assertEquals(7, hook.redactBody(MAPPER.getNodeFactory().numberNode(7)).asInt());
  }

  @Test
  void redactBodyMissingNodeBecomesNullNode() {
    assertTrue(hook.redactBody(MAPPER.missingNode()).isNull());
  }

  @Test
  void redactRawNullStaysNull() {
    assertNull(hook.redactRaw(null));
  }

  @Test
  void redactRawBlankBecomesMarkerJson() {
    assertEquals(MARKER_JSON, hook.redactRaw("   "));
  }

  @Test
  void redactRawUnparseableBecomesMarkerJson() {
    assertEquals(MARKER_JSON, hook.redactRaw("{not-json"));
  }

  @Test
  void redactRawRedactsValidJson() {
    String out = hook.redactRaw("{\"password\":\"" + RAW + "\"}");
    assertTrue(out.contains(RedactionService.REDACTED));
    assertFalse(out.contains(RAW));
  }

  @Test
  void applyCommandRebuildsWithRedactedState() {
    AuditAppendService.AppendCommand cmd = command(
        "{\"password\":\"" + RAW + "\"}", null);
    AuditAppendService.AppendCommand out = hook.apply(cmd);
    assertEquals(cmd.eventId(), out.eventId());
    assertEquals(cmd.churchId(), out.churchId());
    assertEquals(cmd.producerName(), out.producerName());
    assertEquals(cmd.eventType(), out.eventType());
    assertEquals(cmd.actorId(), out.actorId());
    assertEquals(cmd.actorRole(), out.actorRole());
    assertEquals(cmd.actorScope(), out.actorScope());
    assertEquals(cmd.targetType(), out.targetType());
    assertEquals(cmd.targetId(), out.targetId());
    assertEquals(cmd.category(), out.category());
    assertEquals(cmd.action(), out.action());
    assertEquals(cmd.sourceService(), out.sourceService());
    assertEquals(cmd.correlationId(), out.correlationId());
    assertEquals(cmd.outcome(), out.outcome());
    assertEquals(cmd.occurredAt(), out.occurredAt());
    assertEquals(cmd.schemaVersion(), out.schemaVersion());
    assertEquals(cmd.idempotencyKey(), out.idempotencyKey());
    assertTrue(out.beforeJson().contains(RedactionService.REDACTED));
    assertFalse(out.beforeJson().contains(RAW));
    assertNull(out.afterJson());
  }

  @Test
  void applyCommandRejectsNull() {
    assertThrows(NullPointerException.class, () -> hook.apply((AuditAppendService.AppendCommand) null));
  }

  @Test
  void binaryFieldReplacedInObject() throws Exception {
    ObjectNode parent = MAPPER.createObjectNode();
    parent.set("blob", MAPPER.getNodeFactory().binaryNode(new byte[] {1, 2, 3}));
    invoke("scrubObject", new Class<?>[] {ObjectNode.class, int.class}, parent, 0);
    assertEquals(RedactionService.REDACTED, parent.path("blob").asText());
  }

  @Test
  void pojoItemReplacedInArray() throws Exception {
    ArrayNode parent = MAPPER.createArrayNode();
    parent.add(MAPPER.getNodeFactory().pojoNode(new Object()));
    invoke("scrubArray", new Class<?>[] {ArrayNode.class, int.class}, parent, 0);
    assertEquals(RedactionService.REDACTED, parent.path(0).asText());
  }

  @Test
  void overDeepContainerReplaced() throws Exception {
    ObjectNode parent = MAPPER.createObjectNode();
    parent.set("deep", MAPPER.createObjectNode());
    invoke("scrubObject", new Class<?>[] {ObjectNode.class, int.class}, parent, 32);
    assertEquals(RedactionService.REDACTED, parent.path("deep").asText());
  }

  @Test
  void unreadableDecisionTable() throws Exception {
    assertTrue((boolean) invoke("isUnreadable", new Class<?>[] {JsonNode.class, int.class}, null, 0));
    assertTrue((boolean) invoke("isUnreadable", new Class<?>[] {JsonNode.class, int.class},
        MAPPER.missingNode(), 0));
    assertTrue((boolean) invoke("isUnreadable", new Class<?>[] {JsonNode.class, int.class},
        MAPPER.getNodeFactory().binaryNode(new byte[] {1}), 0));
    assertTrue((boolean) invoke("isUnreadable", new Class<?>[] {JsonNode.class, int.class},
        MAPPER.getNodeFactory().pojoNode(new Object()), 0));
    assertTrue((boolean) invoke("isUnreadable", new Class<?>[] {JsonNode.class, int.class},
        MAPPER.createObjectNode(), 32));
    assertTrue((boolean) invoke("isUnreadable", new Class<?>[] {JsonNode.class, int.class},
        MAPPER.createArrayNode(), 32));
    assertFalse((boolean) invoke("isUnreadable", new Class<?>[] {JsonNode.class, int.class},
        MAPPER.getNodeFactory().numberNode(1), 99));
    assertFalse((boolean) invoke("isUnreadable", new Class<?>[] {JsonNode.class, int.class},
        MAPPER.createObjectNode(), 0));
  }

  @Test
  void replaceUnreadableNullBecomesNullNode() throws Exception {
    JsonNode out = invoke("replaceUnreadable", new Class<?>[] {JsonNode.class}, (Object) null);
    assertTrue(out.isNull());
  }

  private AuditAppendService.AppendCommand command(String beforeJson, String afterJson) {
    return new AuditAppendService.AppendCommand(UUID.randomUUID(), 7L, "auth-service",
        "credential.rotate", "admin-1", "SUPER_ADMIN", "church:7",
        AuditEvent.TargetType.CREDENTIAL, "cred-1", AuditEvent.Category.CREDENTIAL,
        "credential.rotate", "auth-service", UUID.randomUUID(), AuditEvent.Outcome.SUCCESS,
        Instant.parse("2026-01-01T00:00:00Z"), 1, "idem-1", beforeJson, afterJson);
  }

  @SuppressWarnings("unchecked")
  private static <T> T invoke(String name, Class<?>[] types, Object... args) throws Exception {
    Method method = RedactionIngressHook.class.getDeclaredMethod(name, types);
    method.setAccessible(true);
    return (T) method.invoke(new RedactionIngressHook(new RedactionService()), args);
  }
}
