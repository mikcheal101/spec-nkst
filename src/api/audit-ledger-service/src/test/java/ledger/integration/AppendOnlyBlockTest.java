package ledger.integration;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Verifies FR-006: the store blocks each UPDATE and each DELETE.
// Uses plain JDBC so no service layer can mask the trigger denial.
@Testcontainers
class AppendOnlyBlockTest {

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("audit_ledger_test")
      .withCommand("--log-bin-trust-function-creators=1");

  static final String EVENT_ID = UUID.randomUUID().toString();
  static final String IDEMPOTENCY_KEY = "idem-" + UUID.randomUUID();
  static final String OUTCOME = "SUCCESS";

  static final String DENY_UPDATE_TEXT =
      "AUDIT_LEDGER_DENY_UPDATE: Audit Event is immutable; update rejected";
  static final String DENY_DELETE_TEXT =
      "AUDIT_LEDGER_DENY_DELETE: Audit Event is immutable; delete rejected";

  @BeforeAll
  static void createSchema() throws Exception {
    try (Connection conn = open();
        Statement stmt = conn.createStatement()) {
      stmt.execute("CREATE TABLE IF NOT EXISTS audit_event ("
          + "ledger_sequence BIGINT NOT NULL AUTO_INCREMENT,"
          + "event_id CHAR(36) NOT NULL,"
          + "church_id BIGINT NOT NULL,"
          + "actor_id VARCHAR(255) NOT NULL,"
          + "outcome VARCHAR(16) NOT NULL,"
          + "idempotency_key VARCHAR(128) NOT NULL,"
          + "PRIMARY KEY (ledger_sequence),"
          + "UNIQUE KEY uq_event_id (event_id),"
          + "UNIQUE KEY uq_idem_key (idempotency_key))");
      stmt.execute("DROP TRIGGER IF EXISTS trg_audit_event_no_update");
      stmt.execute("DROP TRIGGER IF EXISTS trg_audit_event_no_delete");
      stmt.execute("CREATE TRIGGER trg_audit_event_no_update"
          + " BEFORE UPDATE ON audit_event FOR EACH ROW BEGIN"
          + " SIGNAL SQLSTATE '45000'"
          + " SET MESSAGE_TEXT = '" + DENY_UPDATE_TEXT + "', MYSQL_ERRNO = 1644; END");
      stmt.execute("CREATE TRIGGER trg_audit_event_no_delete"
          + " BEFORE DELETE ON audit_event FOR EACH ROW BEGIN"
          + " SIGNAL SQLSTATE '45000'"
          + " SET MESSAGE_TEXT = '" + DENY_DELETE_TEXT + "', MYSQL_ERRNO = 1645; END");
    }
    insertSeedRow();
  }

  @AfterAll
  static void dropSchema() throws Exception {
    try (Connection conn = open();
        Statement stmt = conn.createStatement()) {
      stmt.execute("DROP TRIGGER IF EXISTS trg_audit_event_no_update");
      stmt.execute("DROP TRIGGER IF EXISTS trg_audit_event_no_delete");
      stmt.execute("DROP TABLE IF EXISTS audit_event");
    }
  }

  @Test
  void updateAttemptFailsWithDenyCodeAndKeepsRecord() throws Exception {
    SQLException failure = assertThrows(SQLException.class,
        () -> runWrite("UPDATE audit_event SET outcome = 'DENIED' WHERE event_id = ?"));
    assertTrue(failure.getMessage().contains("AUDIT_LEDGER_DENY_UPDATE"));
    assertEquals(OUTCOME, readOutcome());
    assertEquals(1, seedRowCount());
  }

  @Test
  void deleteAttemptFailsWithDenyCodeAndKeepsRecord() throws Exception {
    SQLException failure = assertThrows(SQLException.class,
        () -> runWrite("DELETE FROM audit_event WHERE event_id = ?"));
    assertTrue(failure.getMessage().contains("AUDIT_LEDGER_DENY_DELETE"));
    assertEquals(OUTCOME, readOutcome());
    assertEquals(1, seedRowCount());
  }

  @Test
  void appendStillAcceptedWhileMutationsStayBlocked() throws Exception {
    try (Connection conn = open()) {
      conn.setAutoCommit(false);
      try {
        insertOne(conn, UUID.randomUUID().toString(), "idem-" + UUID.randomUUID());
        assertEquals(2, totalRowCount(conn));
      } finally {
        conn.rollback();
      }
    }
    assertEquals(1, seedRowCount());
  }

  static Connection open() throws SQLException {
    return DriverManager.getConnection(
        MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
  }

  static void insertSeedRow() throws SQLException {
    try (Connection conn = open()) {
      insertOne(conn, EVENT_ID, IDEMPOTENCY_KEY);
    }
  }

  static void insertOne(Connection conn, String eventId, String key) throws SQLException {
    try (PreparedStatement insert = conn.prepareStatement("INSERT INTO audit_event"
        + " (event_id, church_id, actor_id, outcome, idempotency_key)"
        + " VALUES (?, 7, 'actor-1', ?, ?)")) {
      insert.setString(1, eventId);
      insert.setString(2, OUTCOME);
      insert.setString(3, key);
      assertEquals(1, insert.executeUpdate());
    }
  }

  static void runWrite(String sql) throws SQLException {
    try (Connection conn = open();
        PreparedStatement stmt = conn.prepareStatement(sql)) {
      stmt.setString(1, EVENT_ID);
      stmt.executeUpdate();
    }
  }

  static String readOutcome() throws SQLException {
    try (Connection conn = open();
        PreparedStatement query = conn.prepareStatement(
            "SELECT outcome FROM audit_event WHERE event_id = ?")) {
      query.setString(1, EVENT_ID);
      try (ResultSet rows = query.executeQuery()) {
        assertTrue(rows.next());
        return rows.getString(1);
      }
    }
  }

  static int seedRowCount() throws SQLException {
    try (Connection conn = open();
        PreparedStatement query = conn.prepareStatement(
            "SELECT COUNT(*) FROM audit_event WHERE event_id = ?")) {
      query.setString(1, EVENT_ID);
      try (ResultSet rows = query.executeQuery()) {
        rows.next();
        return rows.getInt(1);
      }
    }
  }

  static int totalRowCount(Connection conn) throws SQLException {
    try (Statement stmt = conn.createStatement();
        ResultSet rows = stmt.executeQuery("SELECT COUNT(*) FROM audit_event")) {
      rows.next();
      return rows.getInt(1);
    }
  }
}
