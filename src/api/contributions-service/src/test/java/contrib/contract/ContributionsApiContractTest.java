package contrib.contract;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

// Pins the checked-in OpenAPI contract for codes the error wire can serve.
// The contract lives outside the module, so it is located by walking up.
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
  void keyConflictIsDocumentedAmongThe409Codes() throws Exception {
    assertTrue(contractText().contains("KEY_CONFLICT"),
        "KEY_CONFLICT is served by ErrorHandler and must be documented");
  }

  @Test
  void unauthorizedDocumentsBothDenyCodes() throws Exception {
    String contract = contractText();
    assertTrue(contract.contains("NO_IDENTITY"), "NO_IDENTITY is documented");
    assertTrue(contract.contains("REVOKED_IDENTITY"), "REVOKED_IDENTITY is documented");
  }
}
