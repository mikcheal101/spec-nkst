package ledger.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Objects;

/**
 * Renders read responses for audit events. It pages rendered event nodes
 * and converts camelCase keys to snake_case. It holds no secrets.
 */
public final class AuditReadPresenter {

  private final ObjectMapper mapper;

  /** Wires the shared mapper used for page nodes. */
  public AuditReadPresenter(ObjectMapper mapper) {
    this.mapper = Objects.requireNonNull(mapper, "mapper");
  }

  /** Builds one page node with events, total, page, and size. */
  public JsonNode pageOf(List<JsonNode> events, long total, int page, int size) {
    ArrayNode array = mapper.createArrayNode();
    for (JsonNode event : events) {
      array.add(event);
    }
    ObjectNode pageNode = mapper.createObjectNode();
    pageNode.set("events", array);
    pageNode.put("total", total);
    pageNode.put("page", page);
    pageNode.put("size", size);
    return pageNode;
  }

  /**
   * Converts one node tree to snake_case keys. It returns leaves unchanged.
   * When two keys normalize to the same snake_case form (for example
   * "eventId" and "event_id"), the later key in iteration order wins.
   * Last-write-wins is deterministic for insertion-ordered nodes and keeps
   * redaction markers intact without inventing new key names.
   */
  public JsonNode snakeCase(JsonNode node) {
    if (node instanceof ObjectNode object) {
      ObjectNode out = mapper.createObjectNode();
      object.properties().forEach(entry ->
          out.set(snakeKey(entry.getKey()), snakeCase(entry.getValue())));
      return out;
    }
    if (node instanceof ArrayNode array) {
      ArrayNode out = mapper.createArrayNode();
      array.forEach(item -> out.add(snakeCase(item)));
      return out;
    }
    return node;
  }

  /**
   * Converts one camelCase key to snake_case. Acronym runs stay together:
   * "eventID" becomes "event_id", not "event_i_d". An underscore is added
   * before an uppercase letter when the previous letter is lowercase or a
   * digit, or when the previous letter is uppercase and the next letter is
   * lowercase (the end of an acronym run, as in "targetURLValue").
   */
  private String snakeKey(String key) {
    StringBuilder out = new StringBuilder(key.length() + 4);
    for (int index = 0; index < key.length(); index++) {
      char current = key.charAt(index);
      if (Character.isUpperCase(current) && index > 0 && needsSeparator(key, index)) {
        out.append('_');
      }
      out.append(Character.toLowerCase(current));
    }
    return out.toString();
  }

  /** Checks whether an underscore precedes the uppercase letter at index. */
  private boolean needsSeparator(String key, int index) {
    char previous = key.charAt(index - 1);
    if (Character.isLowerCase(previous) || Character.isDigit(previous)) {
      return true;
    }
    return Character.isUpperCase(previous) && index + 1 < key.length()
        && Character.isLowerCase(key.charAt(index + 1));
  }
}
