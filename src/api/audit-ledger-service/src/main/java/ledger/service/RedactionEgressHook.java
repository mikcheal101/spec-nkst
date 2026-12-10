package ledger.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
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
  // Null input yields a JSON null node.
  public JsonNode apply(JsonNode response) {
    if (response == null || response.isNull()) {
      return mapper.nullNode();
    }
    return redaction.redact(response.deepCopy());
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
}
