package ledger.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// Baseline proof: a database whose schema was already migrated by the previous
// migrator (audit_event present, no Liquibase history) is marked ran, never
// replayed. Replaying V1 or V4 would fail on the duplicate index and unique
// constraint, so a clean second migration is itself the no-DDL proof.
@Testcontainers
class LegacyBaselineMigrationTest {

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("audit_ledger_baseline")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @Test
  void preExistingLedgerIsMarkedRanInsteadOfReplayed() throws Exception {
    LedgerSchema.migrate(url(), user(), password());
    assertEquals(7, executed());

    // Simulates a schema migrated outside Liquibase: full ledger, no history.
    try (Connection conn = open(); Statement stmt = conn.createStatement()) {
      stmt.execute("DROP TABLE DATABASECHANGELOG");
      stmt.execute("DROP TABLE DATABASECHANGELOGLOCK");
    }

    LedgerSchema.migrate(url(), user(), password());

    assertEquals(1, count("SELECT COUNT(*) FROM DATABASECHANGELOG"
        + " WHERE ID = '000-baseline-legacy' AND EXECTYPE = 'EXECUTED'"));
    assertEquals(7, count("SELECT COUNT(*) FROM DATABASECHANGELOG"
        + " WHERE ID <> '000-baseline-legacy' AND EXECTYPE = 'MARK_RAN'"));
    assertEquals(2, count("SELECT COUNT(*) FROM information_schema.triggers"
        + " WHERE trigger_schema = DATABASE() AND event_object_table = 'audit_event'"));
    assertEquals(1, count("SELECT COUNT(*) FROM information_schema.table_constraints"
        + " WHERE constraint_schema = DATABASE()"
        + " AND constraint_name = 'uq_audit_event_prior_hash'"));
    assertTrue(count("SELECT COUNT(*) FROM audit_event") >= 0);
  }

  static int executed() throws SQLException {
    try (Connection conn = open()) {
      return LedgerSchema.executedChangesets(conn);
    }
  }

  static int count(String sql) throws SQLException {
    try (Connection conn = open(); Statement stmt = conn.createStatement();
        ResultSet rows = stmt.executeQuery(sql)) {
      rows.next();
      return rows.getInt(1);
    }
  }

  static Connection open() throws SQLException {
    return DriverManager.getConnection(url(), user(), password());
  }

  static String url() {
    return MYSQL.getJdbcUrl();
  }

  static String user() {
    return MYSQL.getUsername();
  }

  static String password() {
    return MYSQL.getPassword();
  }
}
