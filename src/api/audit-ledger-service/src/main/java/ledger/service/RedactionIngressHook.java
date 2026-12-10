package ledger.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.NullNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.StringNode;
import java.util.Map;
import java.util.Objects;
import ledger.config.ErrorHandler;
import ledger.domain.RedactionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

// Redacts ingress payloads before persistence (FR-016, FR-018).
// It runs before any write. Stored state holds zero raw secrets.
// It delegates secret detection to RedactionService. It owns
// only ingress plumbing: null guards, unreadable replacement,
// and append command rebuilds.
@Service
public final class RedactionIngressHook {

  private static final int MAX_TRAVERSAL_DEPTH = 32;

  private final RedactionService redaction;
  private final ObjectMapper mapper;

  @Autowired
  public RedactionIngressHook(RedactionService redaction, ObjectMapper mapper) {
    this.redaction = Objects.requireNonNull(redaction, "redaction");
    this.mapper = Objects.requireNonNull(mapper, "mapper");
  }

  // Single-arg wiring for tests. Uses the shared default mapper.
  public RedactionIngressHook(RedactionService redaction) {
    this(redaction, new ObjectMapper());
  }

  // String entry for state columns. Delegates to redactRaw.
  public String apply(String rawJson) {
    return redactRaw(rawJson);
  }

  // Redacts one ingress body before persistence. It never mutates input.
  public JsonNode redactBody(JsonNode body) {
    if (body == null || body.isNull()) {
      throw new ErrorHandler.ValidationFailedException("body");
    }
    return replaceUnreadable(redaction.redact(body.deepCopy()));
  }

  // Redacts one raw JSON state (before or after context). Null stays
  // null because the column permits absence. Blank or unreadable
  // input becomes the quoted marker so the column keeps valid JSON.
  public String redactRaw(String rawJson) {
    if (rawJson == null) {
      return null;
    }
    if (rawJson.isBlank()) {
      return markerJson();
    }
    JsonNode parsed;
    try {
      parsed = mapper.readTree(rawJson);
    } catch (Exception ex) {
      // Never log raw input. It may hold a secret (FR-019).
      return markerJson();
    }
    return replaceUnreadable(redaction.redact(parsed)).toString();
  }

  // Rebuilds one append command with redacted before and after state.
  // Callers persist the returned command, never the input command.
  public AuditAppendService.AppendCommand apply(AuditAppendService.AppendCommand cmd) {
    Objects.requireNonNull(cmd, "cmd");
    return new AuditAppendService.AppendCommand(
        cmd.eventId(),
        cmd.churchId(),
        cmd.producerName(),
        cmd.eventType(),
        cmd.actorId(),
        cmd.actorRole(),
        cmd.actorScope(),
        cmd.targetType(),
        cmd.targetId(),
        cmd.category(),
        cmd.action(),
        cmd.sourceService(),
        cmd.correlationId(),
        cmd.outcome(),
        cmd.occurredAt(),
        cmd.schemaVersion(),
        cmd.idempotencyKey(),
        redactRaw(cmd.beforeJson()),
        redactRaw(cmd.afterJson()));
  }

  // Builds the quoted marker as valid JSON without string concat.
  private String markerJson() {
    return StringNode.valueOf(RedactionService.REDACTED).toString();
  }

  // Replaces unreadable nodes (binary, POJO) with the marker in place.
  // Such values carry no ledger meaning and must never persist raw.
  private JsonNode replaceUnreadable(JsonNode node) {
    if (node == null || node.isMissingNode() || node.isNull()) {
      return NullNode.getInstance();
    }
    scrubInPlace(node, 0);
    return node;
  }

  // Walks one tree and swaps each unreadable or over-deep value.
  private void scrubInPlace(JsonNode node, int depth) {
    if (node.isObject()) {
      scrubObject((ObjectNode) node, depth);
    } else if (node.isArray()) {
      scrubArray((ArrayNode) node, depth);
    }
  }

  // Swaps unreadable or over-deep fields of one object node.
  private void scrubObject(ObjectNode parent, int depth) {
    for (Map.Entry<String, JsonNode> field
        : new java.util.ArrayList<>(parent.properties())) {
      JsonNode child = field.getValue();
      if (isUnreadable(child, depth)) {
        parent.set(field.getKey(), StringNode.valueOf(RedactionService.REDACTED));
      } else {
        scrubInPlace(child, depth + 1);
      }
    }
  }

  // Swaps unreadable or over-deep items of one array node.
  private void scrubArray(ArrayNode parent, int depth) {
    for (int index = 0; index < parent.size(); index++) {
      JsonNode child = parent.get(index);
      if (isUnreadable(child, depth)) {
        parent.set(index, StringNode.valueOf(RedactionService.REDACTED));
      } else {
        scrubInPlace(child, depth + 1);
      }
    }
  }

  // Decides whether one value is unreadable or beyond the depth bound.
  private boolean isUnreadable(JsonNode node, int depth) {
    if (node == null || node.isMissingNode()) {
      return true;
    }
    if (node.isBinary() || node.isPojo()) {
      return true;
    }
    return depth >= MAX_TRAVERSAL_DEPTH && (node.isObject() || node.isArray());
  }
}
