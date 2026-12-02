package com.mikkytrionze.churchmanagement.shared.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Constitution X guard: non-public infrastructure ports in docker-compose.yaml
 * must be published on the loopback interface only. Intentionally public
 * application HTTP ports are asserted explicitly so they cannot drift silently.
 */
class LocalInfrastructurePortBindingTest {

  private static final List<String> LOOPBACK_BINDINGS = List.of(
      "127.0.0.1:9092:9092",
      "127.0.0.1:9094:9094",
      "127.0.0.1:6379:6379",
      "127.0.0.1:7075:7075",
      "127.0.0.1:3307:3306",
      "127.0.0.1:3308:3306",
      "127.0.0.1:3309:3306");

  private static final List<String> FORBIDDEN_BARE_BINDINGS = List.of(
      "9092:9092", "9094:9094", "6379:6379", "7075:7075",
      "3307:3306", "3308:3306", "3309:3306");

  @Test
  void everyNonPublicInfrastructurePortBindsToLoopback() throws IOException {
    String compose = Files.readString(repositoryRoot().resolve("docker-compose.yaml"));

    for (String binding : LOOPBACK_BINDINGS) {
      assertTrue(compose.contains("\"" + binding + "\""),
          () -> "expected loopback binding \"" + binding + "\" in docker-compose.yaml");
    }
    for (String bare : FORBIDDEN_BARE_BINDINGS) {
      assertFalse(compose.contains("\"" + bare + "\""),
          () -> "bare infrastructure publish must not remain in docker-compose.yaml: " + bare);
    }
  }

  @Test
  void intentionallyPublicApplicationHttpPortsAreUnchanged() throws IOException {
    String compose = Files.readString(repositoryRoot().resolve("docker-compose.yaml"));

    assertTrue(compose.contains("\"81:81\""), "auth HTTP port must stay public");
    assertTrue(compose.contains("\"82:82\""), "api HTTP port must stay public");
    assertTrue(compose.contains("\"83:83\""), "announcement HTTP port must stay public");
    // Nginx runs unprivileged on 8080 inside the container; 3000 remains the public port.
    assertTrue(compose.contains("\"3000:8080\""), "web HTTP port must stay public");
    assertTrue(compose.contains("127.0.0.1:7075:7075"), "gRPC port must be loopback only");
  }

  @Test
  void repositoryRootDiscoveryAcceptsSpecifyAndGitMarkers(@TempDir Path tempDir) throws Exception {
    java.lang.reflect.Method discover =
        LocalInfrastructurePortBindingTest.class.getDeclaredMethod("findRepositoryRoot", Path.class);
    discover.setAccessible(true);

    Path specifyRoot = tempDir.resolve("specify-only");
    Files.createDirectories(specifyRoot.resolve(".specify"));
    Path nested = Files.createDirectories(specifyRoot.resolve("src/api/api-service"));
    assertEquals(specifyRoot, discover.invoke(null, nested));

    Path gitRoot = tempDir.resolve("git-only");
    Files.createDirectories(gitRoot.resolve(".git"));
    assertEquals(gitRoot, discover.invoke(null, gitRoot.resolve("nested")));
  }

  private static Path repositoryRoot() {
    String override = System.getenv("NKST_REPO_ROOT");
    Path start = override != null && !override.isBlank()
        ? Paths.get(override)
        : Paths.get(System.getProperty("user.dir"));
    return findRepositoryRoot(start);
  }

  private static Path findRepositoryRoot(Path start) {
    Path current = start.toAbsolutePath();
    while (current != null) {
      if (Files.exists(current.resolve(".git")) || Files.exists(current.resolve(".specify"))) {
        return current;
      }
      current = current.getParent();
    }
    throw new IllegalStateException("could not locate repository root from " + start);
  }
}
