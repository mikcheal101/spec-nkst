package ledger.domain;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.NullNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.StringNode;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

// Single redaction service per research section 7.
// It strips secrets before storage and before response.
// It walks Jackson trees only. It never runs regex on raw JSON.
// Hooks own plumbing. This class owns secret detection.
@Component
public final class RedactionService {

  // Deterministic marker stored for each detected secret value.
  public static final String REDACTED = "[REDACTED]";

  // Maximum traversal depth. Deeper subtrees become the marker.
  // The bound stops stack overflow on hostile payloads.
  public static final int MAX_DEPTH = 20;

  // Lower-cased name fragments that mark a field as secret.
  // Names match after separators are stripped, so api-key,
  // api_key, and apiKey all match the same fragment.
  private static final List<String> SECRET_NAME_PARTS = List.of(
      "password", "passwd", "pwd", "secret", "token",
      "apikey", "accesskey", "clientsecret",
      "privatekey", "refreshtoken", "sessiontoken",
      "idtoken", "authorization", "bearer",
      // A bare credential label holds a secret even with an unshaped value.
      "credential");

  // Value shapes that mark a text value as secret.
  private static final Pattern SECRET_VALUE_PATTERN = Pattern.compile(
      "-----BEGIN [A-Z ]*PRIVATE KEY-----|AKIA[0-9A-Z]{16}|"
          + "eyJ[A-Za-z0-9_-]+\\.eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+|"
          + "(?i)(bearer [A-Za-z0-9\\-._~+/=]+|sk_(live|test)_[A-Za-z0-9]+|"
          + "ghp_[A-Za-z0-9]+|gho_[A-Za-z0-9]+|xox[bap]-[A-Za-z0-9-]+)");

  private final ObjectMapper mapper;

  // Build with a default mapper. Tests use this path.
  public RedactionService() {
    this(new ObjectMapper());
  }

  // Build with the shared mapper from JacksonConfig.
  public RedactionService(ObjectMapper mapper) {
    this.mapper = Objects.requireNonNull(mapper, "mapper");
  }

  // Redact one Jackson tree. Returns a new tree. Input stays unchanged.
  // Null input returns null. Depth beyond MAX_DEPTH becomes the marker.
  public static JsonNode redact(JsonNode node) {
    if (node == null) {
      return null;
    }
    JsonNode copy = node.deepCopy();
    scrub(copy, 0);
    return copy;
  }

  // True when the field name marks a secret-bearing value.
  public static boolean isSensitiveName(String fieldName) {
    if (fieldName == null || fieldName.isBlank()) {
      return false;
    }
    String compact = fieldName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    for (String part : SECRET_NAME_PARTS) {
      if (compact.contains(part)) {
        return true;
      }
    }
    return false;
  }

  // True when the text value matches a known secret shape.
  public static boolean isSensitiveValue(String value) {
    if (value == null || value.isEmpty()) {
      return false;
    }
    return SECRET_VALUE_PATTERN.matcher(value).find();
  }

  // Walk one container node and replace each secret with the marker.
  private static void scrub(JsonNode node, int depth) {
    if (node instanceof ObjectNode object) {
      scrubObject(object, depth);
    } else if (node instanceof ArrayNode array) {
      scrubArray(array, depth);
    }
  }

  // Scrub each field of one object node in place.
  private static void scrubObject(ObjectNode object, int depth) {
    for (Map.Entry<String, JsonNode> field
        : new java.util.ArrayList<>(object.properties())) {
      object.set(field.getKey(), scrubValue(field.getKey(), field.getValue(), depth));
    }
  }

  // Scrub each element of one array node in place.
  private static void scrubArray(ArrayNode array, int depth) {
    for (int index = 0; index < array.size(); index++) {
      array.set(index, scrubValue(null, array.get(index), depth));
    }
  }

  // Resolve the redacted form of one field or element value.
  private static JsonNode scrubValue(String fieldName, JsonNode value, int depth) {
    if (value == null) {
      return NullNode.getInstance();
    }
    if (value.isNull()) {
      return value;
    }
    if (depth + 1 > MAX_DEPTH) {
      return marker();
    }
    if (fieldName != null && isSensitiveName(fieldName)) {
      return marker();
    }
    return scrubNested(value, depth);
  }

  // Nested containers recurse one level deeper; scalar leaks become markers.
  private static JsonNode scrubNested(JsonNode value, int depth) {
    if (value.isObject() || value.isArray()) {
      scrub(value, depth + 1);
      return value;
    }
    if (value.isBinary() || value.isPojo()) {
      return marker();
    }
    if (value.isTextual() && isSensitiveValue(value.textValue())) {
      return marker();
    }
    return value;
  }

  // Build one marker text node without string concat.
  private static StringNode marker() {
    return StringNode.valueOf(REDACTED);
  }
}
