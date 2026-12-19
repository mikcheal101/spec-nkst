package ledger.integration;

import static java.util.Objects.requireNonNull;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// The 005/007 preconditions compare VERSION() numerically against 8.0.30.
// A distro suffix ('8.0.35-0ubuntu0.22.04.1') must not be read as the patch
// component, and MariaDB must never reach MySQL-only syntax: its version is
// numerically newer, so a DBMS type gate has to stay next to the numeric
// check. The exact sqlCheck expression from the changelog runs on real MySQL
// with VERSION() replaced by fixed literals.
@Testcontainers
class VersionGateTest {

  static final String CHANGELOG = "db/changelog/db.changelog-master.yaml";
  static final List<String> CHANGESETS = List.of(
      "005-revoke-ddl-from-app-roles", "007-runtime-least-privilege");

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("audit_ledger_version_gate")
      .withUsername("root")
      .withPassword("test");

  @Test
  void floorAcceptsSupportedVersionsWithDistroSuffix() throws Exception {
    for (String id : CHANGESETS) {
      String check = versionCheck(id);
      assertEquals(1, evaluate(check, "8.0.30"), id + " at the floor");
      assertEquals(1, evaluate(check, "8.0.35-0ubuntu0.22.04.1"),
          id + " must parse the patch from the core before a distro suffix");
      assertEquals(1, evaluate(check, "8.4.0"), id + " on a newer series");
      assertEquals(0, evaluate(check, "8.0.29-0ubuntu0.22.04.1"), id + " below the floor");
      assertEquals(0, evaluate(check, "5.7.44"), id + " on the old series");
    }
  }

  @Test
  void numericCheckAloneWouldAcceptMariaDb() throws Exception {
    // Characterization, not a requirement: 10.11.6 is numerically above
    // 8.0.30, which is exactly why the changelog also gates on dbms type.
    assertEquals(1, evaluate(versionCheck(CHANGESETS.get(0)), "10.11.6-MariaDB"));
  }

  static int evaluate(String check, String version) throws SQLException {
    try (Connection conn = DriverManager.getConnection(
            MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        Statement stmt = conn.createStatement();
        ResultSet rows = stmt.executeQuery(
            check.replace("VERSION()", "'" + version + "'"))) {
      rows.next();
      return rows.getInt(1);
    }
  }

  static String versionCheck(String changesetId) throws Exception {
    String changelog = resource(CHANGELOG);
    int start = changelog.indexOf("id: " + changesetId);
    int next = changelog.indexOf("- changeSet:", start + 1);
    String block = next < 0 ? changelog.substring(start) : changelog.substring(start, next);
    int tag = block.indexOf("sql: >-");
    int lineStart = block.lastIndexOf('\n', tag) + 1;
    int indent = tag - lineStart;
    StringBuilder sql = new StringBuilder();
    int pos = block.indexOf('\n', tag) + 1;
    while (pos < block.length()) {
      int eol = block.indexOf('\n', pos);
      if (eol < 0) {
        eol = block.length();
      }
      String line = block.substring(pos, eol);
      int lead = 0;
      while (lead < line.length() && line.charAt(lead) == ' ') {
        lead++;
      }
      if (!line.isBlank() && lead <= indent) {
        break;
      }
      if (!line.isBlank()) {
        sql.append(line.trim()).append(' ');
      }
      pos = eol + 1;
    }
    return sql.toString().trim();
  }

  static String resource(String path) throws Exception {
    try (InputStream in = requireNonNull(
        VersionGateTest.class.getResourceAsStream("/" + path),
        "resource on the test classpath: " + path)) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
