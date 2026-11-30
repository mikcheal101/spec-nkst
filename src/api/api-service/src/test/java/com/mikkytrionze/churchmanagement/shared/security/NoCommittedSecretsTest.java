package com.mikkytrionze.churchmanagement.shared.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Constitution III guard: runtime secret-bearing properties and compose environment
 * values must be injected from the environment/secret store, never committed literals.
 * The guard covers properties, YAML, compose files, and tracked local env files, and
 * allows explicit non-secret TEST-ONLY fixtures only under test resources.
 */
class NoCommittedSecretsTest {

  private static final Pattern SECRET_KEY = Pattern.compile(
      "(?i)(^|[.\\-_])(password|passwd|secret|api[-_]?key|credential)([.\\-_]|=|:|$)");
  private static final Pattern ENV_PLACEHOLDER =
      Pattern.compile("^\\$\\{[A-Z][A-Z0-9_]*(:\\?[^}]*)?\\}$");
  private static final String TEST_ONLY_MARKER = "TEST-ONLY";

  @Test
  void runtimeSecretPropertiesUseMandatoryEnvironmentPlaceholders() throws IOException {
    List<Path> configs = runtimeConfigFiles();
    assertFalse(configs.isEmpty(), "expected runtime configuration under src/api");

    for (Path file : configs) {
      for (String line : Files.readAllLines(file)) {
        String value = secretValue(line);
        if (value == null) {
          continue;
        }
        assertTrue(ENV_PLACEHOLDER.matcher(value).matches(),
            () -> file + " must inject secrets via an environment placeholder, found: " + line);
      }
    }
  }

  @Test
  void testConfigurationsOnlyUseBlankPlaceholderOrTestOnlyLiterals() throws IOException {
    List<Path> configs = testConfigFiles();
    assertFalse(configs.isEmpty(), "expected test configuration under src/api");

    for (Path file : configs) {
      for (String line : Files.readAllLines(file)) {
        String value = secretValue(line);
        if (value == null) {
          continue;
        }
        assertTrue(value.isEmpty() || ENV_PLACEHOLDER.matcher(value).matches()
                || value.contains(TEST_ONLY_MARKER),
            () -> file + " may only use blank, injected, or TEST-ONLY values, found: " + line);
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

  @Test
  void trackedLocalConfigurationNeverCommitsLiteralSecrets() throws IOException {
    List<Path> tracked = trackedConfigurationFiles();
    assertFalse(tracked.isEmpty(), "expected tracked configuration files to guard");

    for (Path file : tracked) {
      for (String line : Files.readAllLines(file)) {
        String value = secretValue(line);
        if (value == null) {
          continue;
        }
        assertTrue(value.isEmpty() || ENV_PLACEHOLDER.matcher(value).matches()
                || value.contains(TEST_ONLY_MARKER),
            () -> "literal secret in tracked configuration " + file + ": " + line);
      }
    }
  }

  @Test
  void profileSpecificConfigurationFilenamesAreDiscovered() throws Exception {
    java.lang.reflect.Method matcher =
        NoCommittedSecretsTest.class.getDeclaredMethod("isConfigFileName", String.class);
    matcher.setAccessible(true);

    for (String name : List.of(
        "application.properties",
        "application.yml",
        "application.yaml",
        "application-prod.properties",
        "application-test.yml",
        "application.local.yaml",
        "application-e2e.yaml")) {
      assertTrue((Boolean) matcher.invoke(null, name),
          () -> name + " must be scanned as a configuration file");
    }
    for (String name : List.of(
        "application-prod.txt", "bootstrap.yml", "README.md")) {
      assertFalse((Boolean) matcher.invoke(null, name),
          () -> name + " must not be classified as a configuration file");
    }
  }

  private static String secretValue(String line) {
    String trimmed = line.trim();
    if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("-")) {
      return null;
    }
    int separator = trimmed.indexOf('=');
    if (separator < 0) {
      separator = trimmed.indexOf(':');
    }
    if (separator < 0) {
      return null;
    }
    String key = trimmed.substring(0, separator).trim();
    if (!SECRET_KEY.matcher(key).find()) {
      return null;
    }
    return trimmed.substring(separator + 1).trim();
  }

  private static List<Path> runtimeConfigFiles() throws IOException {
    return configurationFiles("src/main/resources");
  }

  private static List<Path> testConfigFiles() throws IOException {
    return configurationFiles("src/test/resources");
  }

  private static List<Path> configurationFiles(String resourcesSegment) throws IOException {
    try (Stream<Path> files = Files.walk(repositoryRoot().resolve("src/api"))) {
      return files
          .filter(Files::isRegularFile)
          .filter(path -> path.toString().contains(resourcesSegment))
          .filter(path -> isConfigFileName(path.getFileName().toString()))
          .toList();
    }
  }

  private static final Pattern CONFIG_FILE_NAME =
      Pattern.compile("^application(?:[-.][A-Za-z0-9._-]+)?\\.(?:properties|yml|yaml)$");

  private static boolean isConfigFileName(String name) {
    return CONFIG_FILE_NAME.matcher(name).matches();
  }

  private static List<Path> trackedConfigurationFiles() throws IOException {
    Path root = repositoryRoot();
    Process process = new ProcessBuilder("git", "ls-files")
        .directory(root.toFile())
        .start();
    String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    String error = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
    try {
      if (process.waitFor() != 0) {
        throw new IllegalStateException("git ls-files failed: " + error);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("interrupted while listing tracked files", e);
    }
    return Arrays.stream(output.split("\\R"))
        .filter(name -> !name.isBlank())
        .map(root::resolve)
        .filter(Files::isRegularFile)
        .filter(path -> {
          String name = path.getFileName().toString();
          return name.startsWith(".env")
              || name.startsWith("docker-compose")
              || isConfigFileName(name);
        })
        .toList();
  }

  private static Path repositoryRoot() {
    String override = System.getenv("NKST_REPO_ROOT");
    Path start = override != null && !override.isBlank()
        ? Paths.get(override)
        : Paths.get(System.getProperty("user.dir"));
    Path current = start.toAbsolutePath();
    while (current != null) {
      if (Files.exists(current.resolve(".git"))
          || Files.exists(current.resolve(".specify"))) {
        return current;
      }
      current = current.getParent();
    }
    throw new IllegalStateException("could not locate repository root from " + start);
  }
}
