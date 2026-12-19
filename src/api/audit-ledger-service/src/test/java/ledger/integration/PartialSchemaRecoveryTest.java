package ledger.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// V2/V3/V4 preconditions must own every artifact of their changeset, not one
// sample. A ledger migrated part-way (one V3 column renamed, one V2 trigger
// present, a same-named non-unique V4 index) still receives the missing
// pieces on the next migration.
@Testcontainers
class PartialSchemaRecoveryTest {

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("audit_ledger_partial")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @BeforeAll
  static void createRuntimeUser() throws Exception {
    execute(MYSQL.getJdbcUrl(), "CREATE USER IF NOT EXISTS 'audit_app'@'%'"
        + " IDENTIFIED BY 'partial-runtime'");
  }

  @Test
  void halfAppliedV3IsCompleted() throws Exception {
    String url = freshDatabase();
    LedgerSchema.migrate(url, user(), password(), "v1", "v2");
    execute(url, "ALTER TABLE fallback_buffer"
        + " CHANGE COLUMN ledger_intent_seq ledger_intent_sequence BIGINT NOT NULL"
        + " COMMENT 'Ledger-intent order for replay'");

    LedgerSchema.migrate(url, user(), password());

    assertEquals(1, count(url, "SELECT COUNT(*) FROM information_schema.COLUMNS"
        + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'fallback_buffer'"
        + " AND COLUMN_NAME = 'next_retry_time'"));
    assertEquals(0, count(url, "SELECT COUNT(*) FROM information_schema.COLUMNS"
        + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'fallback_buffer'"
        + " AND COLUMN_NAME IN ('next_retry_at', 'ledger_intent_seq')"));
  }

  @Test
  void partialV2IsCompleted() throws Exception {
    String url = freshDatabase();
    LedgerSchema.migrate(url, user(), password(), "v1");
    execute(url, "CREATE TRIGGER trg_audit_event_no_update BEFORE UPDATE ON audit_event"
        + " FOR EACH ROW BEGIN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'partial'; END");

    LedgerSchema.migrate(url, user(), password());

    assertEquals(2, count(url, "SELECT COUNT(*) FROM information_schema.TRIGGERS"
        + " WHERE TRIGGER_SCHEMA = DATABASE() AND EVENT_OBJECT_TABLE = 'audit_event'"));
    assertEquals(1, count(url, "SELECT COUNT(*) FROM information_schema.TABLE_PRIVILEGES"
        + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'audit_event'"
        + " AND GRANTEE = '''audit_app''@''%''' AND PRIVILEGE_TYPE = 'INSERT'"));
  }

  @Test
  void wrongShapedPriorHashIndexIsReplaced() throws Exception {
    String url = freshDatabase();
    LedgerSchema.migrate(url, user(), password(), "v1");
    execute(url, "CREATE INDEX uq_audit_event_prior_hash ON audit_event (event_id)");

    LedgerSchema.migrate(url, user(), password());

    assertEquals(1, count(url, "SELECT COUNT(*) FROM information_schema.STATISTICS"
        + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'audit_event'"
        + " AND INDEX_NAME = 'uq_audit_event_prior_hash'"
        + " AND NON_UNIQUE = 0 AND COLUMN_NAME = 'prior_hash'"));
    assertEquals(1, count(url, "SELECT COUNT(*) FROM information_schema.STATISTICS"
        + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'audit_event'"
        + " AND INDEX_NAME = 'uq_audit_event_prior_hash'"));
  }

  private static String freshDatabase() throws SQLException {
    String database = "audit_partial_" + UUID.randomUUID().toString().replace("-", "");
    execute(MYSQL.getJdbcUrl(), "CREATE DATABASE " + database);
    return MYSQL.getJdbcUrl().replace(MYSQL.getDatabaseName(), database);
  }

  static void execute(String url, String sql) throws SQLException {
    try (Connection conn = open(url); Statement stmt = conn.createStatement()) {
      stmt.execute(sql);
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
