package com.mikkytrionze.churchmanagement.shared.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Constitution III guard: runtime secret-bearing properties and compose environment
 * values must be injected from the environment/secret store, never committed literals.
 */
class NoCommittedSecretsTest {

  @Test
  void runtimeSecretPropertiesUseMandatoryEnvironmentPlaceholders() throws IOException {
    List<Path> properties = mainRuntimeProperties();
    assertFalse(properties.isEmpty(), "expected runtime application.properties files under src/api");

    for (Path file : properties) {
      for (String line : Files.readAllLines(file)) {
        if (!line.matches("\\s*(jwt\\.secret|spring\\.datasource\\.password)\\s*=.*")) {
          continue;
        }
        String value = line.substring(line.indexOf('=') + 1).trim();
        assertTrue(
            value.matches("\\$\\{[A-Z][A-Z0-9_]*\\}"),
            () -> file + " must inject secrets via an environment placeholder, found: " + line);
      }
    }
  }

  @Test
  void composeInjectsDatabaseAndJwtSecretsFromEnvironment() throws IOException {
    String compose = Files.readString(repositoryRoot().resolve("docker-compose.yaml"));
    List<String> secretLines = compose.lines()
        .filter(line -> line.matches("\\s*(SPRING_DATASOURCE_PASSWORD|MYSQL_PASSWORD|MYSQL_ROOT_PASSWORD|JWT_SECRET):\\s*.*"))
        .toList();

    assertFalse(secretLines.isEmpty(), "expected secret-bearing compose environment entries");
    for (String line : secretLines) {
      String value = line.substring(line.indexOf(':') + 1).trim();
      assertTrue(value.startsWith("${") && value.contains(":?") && value.endsWith("}"),
          () -> "compose must require injected secrets, found: " + line);
    }
    assertTrue(compose.contains("SPRING_DATASOURCE_PASSWORD: ${DB_PASSWORD:"), "api database password must come from DB_PASSWORD");
    assertTrue(compose.contains("MYSQL_PASSWORD: ${DB_PASSWORD:"), "mysql user password must come from DB_PASSWORD");
    assertTrue(compose.contains("MYSQL_ROOT_PASSWORD: ${DB_ROOT_PASSWORD:"), "mysql root password must come from DB_ROOT_PASSWORD");
    assertTrue(compose.contains("JWT_SECRET: ${JWT_SECRET:"), "JWT signing key must come from JWT_SECRET");
  }

  private static List<Path> mainRuntimeProperties() throws IOException {
    try (Stream<Path> files = Files.walk(repositoryRoot().resolve("src/api"))) {
      return files
          .filter(path -> path.getFileName().toString().equals("application.properties"))
          .filter(path -> path.toString().contains("src/main/resources"))
          .toList();
    }
  }

  private static Path repositoryRoot() {
    Path current = Paths.get(System.getProperty("user.dir")).toAbsolutePath();
    while (current != null) {
      if (Files.exists(current.resolve(".git"))) {
        return current;
      }
      current = current.getParent();
    }
    throw new IllegalStateException("could not locate repository root from " + System.getProperty("user.dir"));
  }
}
