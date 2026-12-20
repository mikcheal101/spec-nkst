package ledger.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// Baseline proof: a database whose schema was already migrated by the previous
// migrator (audit_event present, no Liquibase history) is marked ran where its
// artifacts exist, never replayed, while the re-runnable security changesets
// still execute. Replaying V1 or V4 would fail on the duplicate index and unique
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
    String url = freshDatabase();
    LedgerSchema.migrate(url, user(), password());
    assertEquals(7, executed(url));
    dropLiquibaseHistory(url);

    LedgerSchema.migrate(url, user(), password());

    assertEquals(1, count(url, "SELECT COUNT(*) FROM DATABASECHANGELOG"
        + " WHERE ID = '000-baseline-legacy' AND EXECTYPE = 'EXECUTED'"));
    assertEquals(8, count(url, "SELECT COUNT(*) FROM DATABASECHANGELOG"
        + " WHERE ID IN ('001-audit-event', '002-append-only-guards',"
        + " '003a-fallback-intent-sequence', '003b-fallback-retry-time',"
        + " '004a-prior-hash-unique-drop-wrong-shape', '004-prior-hash-unique',"
        + " '006-immutability-triggers-no-update', '006-immutability-triggers-no-delete')"
        + " AND EXECTYPE = 'MARK_RAN'"));
    // Run-always security changesets apply every time.
    assertEquals(2, count(url, "SELECT COUNT(DISTINCT ID) FROM DATABASECHANGELOG"
        + " WHERE ID IN ('005-revoke-ddl-from-app-roles',"
        + " '007-runtime-least-privilege') AND EXECTYPE = 'EXECUTED'"));
    assertEquals(2, count(url, "SELECT COUNT(*) FROM information_schema.triggers"
        + " WHERE trigger_schema = DATABASE() AND event_object_table = 'audit_event'"));
    assertEquals(1, count(url, "SELECT COUNT(*) FROM information_schema.table_constraints"
        + " WHERE constraint_schema = DATABASE()"
        + " AND constraint_name = 'uq_audit_event_prior_hash'"));
  }

  @Test
  void partiallyMigratedLedgerReceivesTheMissingSecurityControls() throws Exception {
    String url = freshDatabase();
    // Staging-like state: the legacy migrator stopped after V5, so neither the
    // V6 immutability triggers nor the V7 least-privilege revokes are applied.
    LedgerSchema.migrate(url, user(), password(), "v1,v2,v3,v4,v5");
    grantExcessSchemaPrivilege(url);
    dropLiquibaseHistory(url);

    LedgerSchema.migrate(url, user(), password());

    assertEquals(2, count(url, "SELECT COUNT(*) FROM information_schema.triggers"
        + " WHERE trigger_schema = DATABASE() AND event_object_table = 'audit_event'"));
    assertEquals(0, count(url, "SELECT COUNT(*) FROM information_schema.schema_privileges"
        + " WHERE table_schema = DATABASE() AND grantee = '''audit_app''@''%'''"
        + " AND privilege_type = 'ALTER'"));
    assertEquals(2, count(url, "SELECT COUNT(DISTINCT ID) FROM DATABASECHANGELOG"
        + " WHERE ID IN ('005-revoke-ddl-from-app-roles', '007-runtime-least-privilege')"
        + " AND EXECTYPE = 'EXECUTED'"));
  }

  /** One throwaway database per test method; the container is shared. */
  private static String freshDatabase() throws SQLException {
    String database = "audit_" + UUID.randomUUID().toString().replace("-", "");
    try (Connection conn = open(MYSQL.getJdbcUrl());
        Statement stmt = conn.createStatement()) {
      stmt.execute("CREATE DATABASE " + database);
    }
    return MYSQL.getJdbcUrl().replace(MYSQL.getDatabaseName(), database);
  }

  private static void grantExcessSchemaPrivilege(String url) throws SQLException {
    try (Connection conn = open(url); Statement stmt = conn.createStatement()) {
      stmt.execute("GRANT ALTER ON `" + conn.getCatalog() + "`.* TO 'audit_app'@'%'");
    }
  }

  private static void dropLiquibaseHistory(String url) throws SQLException {
    try (Connection conn = open(url); Statement stmt = conn.createStatement()) {
      stmt.execute("DROP TABLE DATABASECHANGELOG");
      stmt.execute("DROP TABLE DATABASECHANGELOGLOCK");
    }
  }

  static int executed(String url) throws SQLException {
    try (Connection conn = open(url)) {
      return LedgerSchema.executedChangesets(conn);
    }
  }

  static int count(String url, String sql) throws SQLException {
    try (Connection conn = open(url); Statement stmt = conn.createStatement();
        ResultSet rows = stmt.executeQuery(sql)) {
      rows.next();
      return rows.getInt(1);
    }
  }

  static Connection open(String url) throws SQLException {
    return DriverManager.getConnection(url, user(), password());
  }

  static String user() {
    return MYSQL.getUsername();
  }

  static String password() {
    return MYSQL.getPassword();
  }
}
