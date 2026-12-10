package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import ledger.service.AuditReadPresenter;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

// Presenter tests for 021-audit-log-ledger. No Spring, no Docker.
class AuditReadPresenterTest {

  private final ObjectMapper mapper = new ObjectMapper();
  private final AuditReadPresenter presenter = new AuditReadPresenter(mapper);

  @Test
  void pageEnvelopeCarriesEventsTotalPageSize() {
    ObjectNode first = mapper.createObjectNode();
    first.put("event_id", "e-1");
    ObjectNode second = mapper.createObjectNode();
    second.put("event_id", "e-2");

    JsonNode page = presenter.pageOf(List.of(first, second), 42L, 2, 10);

    assertEquals(2, page.path("events").size());
    assertEquals("e-1", page.path("events").path(0).path("event_id").asText());
    assertEquals("e-2", page.path("events").path(1).path("event_id").asText());
    assertEquals(42L, page.path("total").asLong());
    assertEquals(2, page.path("page").asInt());
    assertEquals(10, page.path("size").asInt());
  }

  @Test
  void emptyPageKeepsEnvelopeShape() {
    JsonNode page = presenter.pageOf(List.of(), 0L, 1, 20);

    assertTrue(page.path("events").isArray());
    assertEquals(0, page.path("events").size());
    assertEquals(0L, page.path("total").asLong());
    assertEquals(1, page.path("page").asInt());
    assertEquals(20, page.path("size").asInt());
  }

  @Test
  void camelCaseKeysBecomeSnakeCase() {
    ObjectNode root = mapper.createObjectNode();
    root.put("eventId", "e-1");
    root.put("churchId", "7");
    root.put("actorId", "actor-1");
    root.put("already_snake", "kept");

    JsonNode out = presenter.snakeCase(root);

    assertEquals("e-1", out.path("event_id").asText());
    assertEquals("7", out.path("church_id").asText());
    assertEquals("actor-1", out.path("actor_id").asText());
    assertEquals("kept", out.path("already_snake").asText());
    assertTrue(out.path("eventId").isMissingNode());
  }

  @Test
  void acronymRunsStayTogether() {
    ObjectNode root = mapper.createObjectNode();
    root.put("eventID", "e-1");
    root.put("correlationID", "c-1");
    root.put("targetURLValue", "v-1");
    root.put("ledgerSequence", "7");

    JsonNode out = presenter.snakeCase(root);

    assertEquals("e-1", out.path("event_id").asText());
    assertEquals("c-1", out.path("correlation_id").asText());
    assertEquals("v-1", out.path("target_url_value").asText());
    assertEquals("7", out.path("ledger_sequence").asText());
  }

  @Test
  void collidingKeysLastWriteWins() {
    ObjectNode root = mapper.createObjectNode();
    root.put("eventId", "first");
    root.put("event_id", "second");

    JsonNode out = presenter.snakeCase(root);

    assertEquals("second", out.path("event_id").asText());
    assertEquals(1, out.size());
  }

  @Test
  void nestedObjectsAndArraysConvert() {
    ObjectNode payload = mapper.createObjectNode();
    payload.put("secretToken", "shh");
    ObjectNode nested = mapper.createObjectNode();
    nested.put("targetId", "t-9");
    nested.set("payload", payload);
    ArrayNode events = mapper.createArrayNode();
    ObjectNode item = mapper.createObjectNode();
    item.put("correlationId", "c-1");
    events.add(item);
    nested.set("eventList", events);
    ObjectNode root = mapper.createObjectNode();
    root.set("auditEvent", nested);

    JsonNode out = presenter.snakeCase(root);

    assertEquals("t-9", out.path("audit_event").path("target_id").asText());
    assertEquals("shh", out.path("audit_event").path("payload").path("secret_token").asText());
    assertEquals("c-1",
        out.path("audit_event").path("event_list").path(0).path("correlation_id").asText());
  }

  @Test
  void redactedMarkerPreserved() {
    ObjectNode payload = mapper.createObjectNode();
    payload.put("userName", "alice");
    payload.put("secretToken", "[REDACTED]");
    ObjectNode root = mapper.createObjectNode();
    root.set("payloadData", payload);

    JsonNode out = presenter.snakeCase(root);

    assertEquals("[REDACTED]", out.path("payload_data").path("secret_token").asText());
    assertEquals("alice", out.path("payload_data").path("user_name").asText());
  }

  @Test
  void leavesPassThroughUnchanged() {
    assertEquals("[REDACTED]", presenter.snakeCase(mapper.valueToTree("[REDACTED]")).asText());
    assertEquals(7, presenter.snakeCase(mapper.valueToTree(7)).asInt());
    assertTrue(presenter.snakeCase(mapper.createObjectNode()).isObject());
  }
}
