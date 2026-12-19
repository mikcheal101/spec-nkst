package ledger.integration;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// A level that is visible but cannot be revoked must stop the migration.
// This migrator can read mysql.* (so the global SELECT/INSERT on audit_app
// are visible) but holds no global grant option and no CREATE USER, so the
// global revoke fails and V7 must SIGNAL instead of passing. SELECT/INSERT
// are not exempt at global scope: they belong to the audit tables only.
// This is the loud-failure branch of V7.
@Testcontainers
class V7DenySignalTest {

  static final String DATABASE = "audit_ledger_v7_deny";
  static final String MIGRATOR = "audit_migrator";
  static final String MIGRATOR_PASSWORD = "mig-" + UUID.randomUUID();
  static final String RUNTIME_PASSWORD = "rt-" + UUID.randomUUID();

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName(DATABASE)
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @BeforeAll
  static void provision() throws Exception {
    try (Connection conn = root(); Statement stmt = conn.createStatement()) {
      stmt.execute("CREATE USER IF NOT EXISTS '" + MIGRATOR + "'@'%' IDENTIFIED BY '" + MIGRATOR_PASSWORD + "'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      stmt.execute("CREATE USER IF NOT EXISTS 'audit_app'@'%' IDENTIFIED BY '" + RUNTIME_PASSWORD + "'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      stmt.execute("GRANT ALL PRIVILEGES ON `" + DATABASE + "`.* TO '" + MIGRATOR + "'@'%' WITH GRANT OPTION"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      stmt.execute("GRANT CREATE ROLE ON *.* TO '" + MIGRATOR + "'@'%'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      // Visible metadata, no global grant option: the global revoke must fail.
      stmt.execute("GRANT SELECT ON mysql.* TO '" + MIGRATOR + "'@'%'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      // Only SELECT/INSERT: the pre-fix post-check exempted them, so this is
      // the red proof that global read/write is no longer tolerated.
      stmt.execute("GRANT SELECT, INSERT ON *.* TO 'audit_app'@'%'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
    }
  }

  @Test
  void unrevokableGlobalGrantFailsTheMigrationLoudly() {
    IllegalStateException failure = assertThrows(IllegalStateException.class,
        () -> LedgerSchema.migrate(MYSQL.getJdbcUrl(), MIGRATOR, MIGRATOR_PASSWORD));

    assertTrue(messages(failure).contains("AUDIT_LEDGER_V7_DENY_GLOBAL"),
        "expected the V7 deny signal, got: " + messages(failure));
  }

  static String messages(Throwable failure) {
    StringBuilder text = new StringBuilder();
    for (Throwable current = failure; current != null; current = current.getCause()) {
      if (current.getMessage() != null) {
        text.append(current.getMessage()).append(' ');
      }
    }
    return text.toString();
  }

  static Connection root() throws SQLException {
    return DriverManager.getConnection(
        MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
  }
}
