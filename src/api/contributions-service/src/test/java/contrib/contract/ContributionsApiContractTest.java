package contrib.contract;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

// Pins the checked-in OpenAPI contract per section, not per document: a code
// that only appears elsewhere (or in a trailing comment) must not satisfy a
// response pin. The contract lives outside the module, so it is located by
// walking up.
class ContributionsApiContractTest {

  private static final String CONTRACT =
      "specs/028-platform-stabilization/contracts/contributions-api.openapi.yaml";

  private static String contractText() throws IOException {
    Path start = Path.of(System.getProperty("user.dir")).toAbsolutePath();
    Path current = start;
    for (int depth = 0; depth < 8; depth++) {
      Path candidate = current.resolve(CONTRACT);
      if (Files.isRegularFile(candidate)) {
        return Files.readString(candidate, StandardCharsets.UTF_8);
      }
      Path parent = current.getParent();
      if (parent == null || parent.equals(current)) {
        break;
      }
      current = parent;
    }
    throw new IOException("contributions contract not found from " + start);
  }

  @Test
  void bankTransfer409SectionDocumentsItsConflictCodes() throws Exception {
    String section = section(contractText(), "paths:",
        "/api/v1/contributions/bank-transfer/initiate:", "post:", "responses:", "'409':");
    assertTrue(section.contains("KEY_CONFLICT"),
        "KEY_CONFLICT belongs to the BankTransfer 409 response, not elsewhere: " + section);
  }

  @Test
  void unauthorizedResponseDocumentsBothDenyCodes() throws Exception {
    String section = section(contractText(), "components:", "responses:", "Unauthorized:");
    assertTrue(section.contains("NO_IDENTITY"), "NO_IDENTITY is documented: " + section);
    assertTrue(section.contains("REVOKED_IDENTITY"), "REVOKED_IDENTITY is documented: " + section);
  }

  // Returns the indented block under the given key path. Each key must be a
  // whole line at the expected depth, so a nested duplicate cannot match.
  private static String section(String text, String... keys) throws IOException {
    List<String> lines = text.lines().toList();
    int from = 0;
    int indent = 0;
    for (String key : keys) {
      int found = -1;
      for (int i = from; i < lines.size(); i++) {
        String line = lines.get(i);
        if (line.isBlank()) {
          continue;
        }
        int current = indentOf(line);
        if (current < indent) {
          break;
        }
        if (current == indent && line.strip().equals(key)) {
          found = i;
          break;
        }
      }
      if (found < 0) {
        throw new IOException("missing YAML section " + key + " under " + String.join(" > ", keys));
      }
      from = found + 1;
      indent += 2;
    }
    StringBuilder block = new StringBuilder();
    for (int i = from; i < lines.size(); i++) {
      String line = lines.get(i);
      if (!line.isBlank() && indentOf(line) < indent) {
        break;
      }
      block.append(line).append('\n');
    }
    return block.toString();
  }

  private static int indentOf(String line) {
    int spaces = 0;
    while (spaces < line.length() && line.charAt(spaces) == ' ') {
      spaces++;
    }
    return spaces;
  }
}
