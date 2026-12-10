package ledger.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.StringNode;
import java.util.Map;
import java.util.Objects;
import ledger.domain.AuditEvent;
import ledger.domain.RedactionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

// Redacts each secret before the service returns a response.
// It implements FR-017. It uses the Jackson serializer only.
// It performs no string concat. It logs no payload data.
@Service
public final class RedactionEgressHook {

  private final RedactionService redaction;
  private final ObjectMapper mapper;

  @Autowired
  public RedactionEgressHook(RedactionService redaction, ObjectMapper mapper) {
    this.redaction = Objects.requireNonNull(redaction, "redaction");
    this.mapper = Objects.requireNonNull(mapper, "mapper");
  }

  // Single-arg wiring for tests. Uses the shared default mapper.
  public RedactionEgressHook(RedactionService redaction) {
    this(redaction, new ObjectMapper());
  }

  // Redacts one response tree before it leaves the service.
  // It never mutates the input. It returns a redacted copy.
  // Null input yields a JSON null node. Embedded JSON text
  // blobs are parsed and redacted too, keeping text shape.
  public JsonNode apply(JsonNode response) {
    if (response == null || response.isNull()) {
      return mapper.nullNode();
    }
    JsonNode copy = redaction.redact(response.deepCopy());
    scrubEmbeddedJson(copy, 0);
    return copy;
  }

  // Serializes one stored event, then redacts the tree.
  // The serializer carries the full event shape.
  // Redaction replaces each secret value with the marker.
  public JsonNode fromEvent(AuditEvent event) {
    if (event == null) {
      return mapper.nullNode();
    }
    return apply(mapper.valueToTree(event));
  }

  // Walks one egress tree and redacts embedded JSON text blobs.
  // Stored before and after state serializes as escaped JSON text,
  // so field-name and value-shape checks miss secrets hidden inside.
  // A blob that parses to a container is redacted and stored back as
  // text, preserving the served shape. Plain text never parses to a
  // container and passes through, so the marker text stays intact.
  private void scrubEmbeddedJson(JsonNode node, int depth) {
    if (node instanceof ObjectNode object) {
      for (Map.Entry<String, JsonNode> field
          : new java.util.ArrayList<>(object.properties())) {
        object.set(field.getKey(), scrubEmbeddedValue(field.getValue(), depth));
      }
    } else if (node instanceof ArrayNode array) {
      for (int index = 0; index < array.size(); index++) {
        array.set(index, scrubEmbeddedValue(array.get(index), depth));
      }
    }
  }

  // Resolves the egress form of one value, redacting embedded blobs.
  private JsonNode scrubEmbeddedValue(JsonNode value, int depth) {
    if (value == null || value.isNull()) {
      return mapper.nullNode();
    }
    if (value.isObject() || value.isArray()) {
      scrubEmbeddedJson(value, depth + 1);
      return value;
    }
    if (!value.isTextual()) {
      return value;
    }
    if (depth > RedactionService.MAX_DEPTH) {
      return StringNode.valueOf(RedactionService.REDACTED);
    }
    JsonNode parsed = tryParseContainer(value.textValue());
    if (parsed == null) {
      return value;
    }
    JsonNode redacted = RedactionService.redact(parsed);
    scrubEmbeddedJson(redacted, depth + 1);
    return StringNode.valueOf(redacted.toString());
  }

  // Parses one text blob, keeping it only when it holds JSON object or array.
  private JsonNode tryParseContainer(String text) {
    if (text == null || text.isBlank()) {
      return null;
    }
    JsonNode parsed;
    try {
      parsed = mapper.readTree(text);
    } catch (Exception ex) {
      return null;
    }
    if (parsed != null && (parsed.isObject() || parsed.isArray())) {
      return parsed;
    }
    return null;
  }
}
