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

// Run-always security changesets must re-assert their controls on every
// migration, even when Liquibase history says they already ran. A privilege
// re-granted after the first migration is removed by the next one, and a
// weakened denial trigger is restored to its canonical body.
@Testcontainers
class SecurityChangesetReapplyTest {

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("audit_ledger_reapply")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  static boolean migrated;

  @Test
  void reGrantedSchemaPrivilegeIsRevokedOnNextMigration() throws Exception {
    migrateOnce();
    execute("GRANT ALTER ON `" + database() + "`.* TO 'audit_app'@'%'");
    migrateAgain();

    assertEquals(0, count("SELECT COUNT(*) FROM information_schema.SCHEMA_PRIVILEGES"
        + " WHERE TABLE_SCHEMA = DATABASE() AND GRANTEE = '''audit_app''@''%'''"
        + " AND PRIVILEGE_TYPE = 'ALTER'"));
  }

  @Test
  void weakenedTriggerIsRestoredOnNextMigration() throws Exception {
    migrateOnce();
    execute("DROP TRIGGER IF EXISTS trg_audit_event_no_update");
    execute("CREATE TRIGGER trg_audit_event_no_update BEFORE UPDATE ON audit_event"
        + " FOR EACH ROW SET @v7_weakened = 1");
    migrateAgain();

    assertEquals(1, count("SELECT COUNT(*) FROM information_schema.TRIGGERS"
        + " WHERE TRIGGER_SCHEMA = DATABASE() AND TRIGGER_NAME = 'trg_audit_event_no_update'"
        + " AND ACTION_STATEMENT LIKE '%AUDIT_LEDGER_DENY_UPDATE%'"
        + " AND ACTION_STATEMENT LIKE '%MYSQL_ERRNO = 1644%'"));
  }

  @Test
  void driftedTriggerThatKeepsBothMarkersIsRestoredOnNextMigration() throws Exception {
    migrateOnce();
    execute("DROP TRIGGER IF EXISTS trg_audit_event_no_update");
    execute("CREATE TRIGGER trg_audit_event_no_update BEFORE UPDATE ON audit_event"
        + " FOR EACH ROW BEGIN\n"
        + " -- AUDIT_LEDGER_DENY_UPDATE marker in a comment, MYSQL_ERRNO = 1644\n"
        + " SET @v7_drifted = 1;\n"
        + " END");
    migrateAgain();

    assertEquals(1, count("SELECT COUNT(*) FROM information_schema.TRIGGERS"
        + " WHERE TRIGGER_SCHEMA = DATABASE() AND TRIGGER_NAME = 'trg_audit_event_no_update'"
        + " AND ACTION_STATEMENT LIKE '%SIGNAL SQLSTATE%'"
        + " AND ACTION_STATEMENT LIKE '%AUDIT_LEDGER_DENY_UPDATE%'"
        + " AND ACTION_STATEMENT NOT LIKE '%v7_drifted%'"));
  }

  @Test
  void reapplyToleratesRolesDroppedAfterTheFirstMigration() throws Exception {
    migrateOnce();
    execute("DROP ROLE IF EXISTS 'audit_writer', 'audit_reader'");
    try {
      migrateAgain();
    } finally {
      execute("CREATE ROLE IF NOT EXISTS 'audit_writer', 'audit_reader'");
    }
  }

  static void migrateOnce() {
    if (!migrated) {
      LedgerSchema.migrate(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
      migrated = true;
    }
  }

  static void migrateAgain() {
    LedgerSchema.migrate(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
  }

  static String database() {
    return MYSQL.getDatabaseName();
  }

  static void execute(String sql) throws SQLException {
    try (Connection conn = open(); Statement stmt = conn.createStatement()) {
      stmt.execute(sql);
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
    return DriverManager.getConnection(
        MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
  }
}
