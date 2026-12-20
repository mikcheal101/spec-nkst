package ledger.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// The exact trigger-body precondition must leave a canonical trigger alone:
// a false drift would open a DROP/CREATE window on every runAlways pass.
// The general log is the oracle: it records the statements Liquibase really
// sent, so zero trigger DDL is proof, not an absence of evidence. A real
// drift is recreated first to prove the oracle is not vacuous.
@Testcontainers
class CanonicalTriggerReapplyTest {

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("audit_ledger_trigger_reapply")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @Test
  void canonicalTriggersAreNeverDroppedOrCreatedAgain() throws Exception {
    migrate();
    assertEquals(List.of(), triggerDdlDuring(CanonicalTriggerReapplyTest::migrate),
        "a canonical trigger must not be recreated");

    execute("DROP TRIGGER IF EXISTS trg_audit_event_no_update");
    execute("CREATE TRIGGER trg_audit_event_no_update BEFORE UPDATE ON audit_event"
        + " FOR EACH ROW SET @drifted = 1");
    List<String> drifted = triggerDdlDuring(CanonicalTriggerReapplyTest::migrate);
    assertTrue(drifted.stream().anyMatch(sql -> sql.contains("trg_audit_event_no_update")),
        "the capture must see a real drift, got: " + drifted);

    assertEquals(List.of(), triggerDdlDuring(CanonicalTriggerReapplyTest::migrate),
        "restored canonical triggers must not be recreated again");
  }

  @FunctionalInterface
  interface SqlAction {
    void run() throws Exception;
  }

  static List<String> triggerDdlDuring(SqlAction action) throws Exception {
    execute("SET GLOBAL log_output = 'TABLE'");
    execute("SET GLOBAL general_log = 'ON'");
    execute("TRUNCATE TABLE mysql.general_log");
    try {
      action.run();
    } finally {
      execute("SET GLOBAL general_log = 'OFF'");
    }
    List<String> statements = new ArrayList<>();
    try (Connection conn = open(); Statement stmt = conn.createStatement();
        ResultSet rows = stmt.executeQuery("SELECT argument FROM mysql.general_log"
            + " WHERE argument LIKE '%DROP TRIGGER%'"
            + " OR argument LIKE '%CREATE TRIGGER%' ORDER BY event_time")) {
      while (rows.next()) {
        statements.add(rows.getString(1));
      }
    }
    return statements;
  }

  static void migrate() {
    LedgerSchema.migrate(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
  }

  static void execute(String sql) throws SQLException {
    try (Connection conn = open(); Statement stmt = conn.createStatement()) {
      stmt.execute(sql);
    }
  }

  static Connection open() throws SQLException {
    return DriverManager.getConnection(
        MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
  }
}
