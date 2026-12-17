package ledger.integration;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// T073 [US3]: the immutability triggers deny UPDATE and DELETE even for an
// elevated session (root, full privileges), per FR-006 and research D2.
// Red proof: before the triggers exist (Flyway target 1) both writes succeed.
// Then the full V1-V7 migration set applies and both writes are denied.
@Testcontainers
class ImmutabilityTriggerTest {

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("audit_ledger_trigger")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  static final String DENY_UPDATE = "AUDIT_LEDGER_DENY_UPDATE";
  static final String DENY_DELETE = "AUDIT_LEDGER_DENY_DELETE";
  static final String EVENT_ID = UUID.randomUUID().toString();

  static boolean preTriggerUpdateSucceeded;
  static boolean preTriggerDeleteSucceeded;

  @BeforeAll
  static void proveRedThenMigrate() throws Exception {
    flyway("1");
    insertSeedRow();
    preTriggerUpdateSucceeded = runWrite(
        "UPDATE audit_event SET actor_id = 'tampered' WHERE event_id = ?") == 1;
    preTriggerDeleteSucceeded = runWrite(
        "DELETE FROM audit_event WHERE event_id = ?") == 1;
    insertSeedRow();
    flyway(null);
  }

  @Test
  void redProofMutationsSucceedBeforeTriggersExist() {
    assertTrue(preTriggerUpdateSucceeded, "UPDATE must succeed before the trigger");
    assertTrue(preTriggerDeleteSucceeded, "DELETE must succeed before the trigger");
  }

  @Test
  void elevatedSessionUpdateIsDeniedAndRowIsKept() throws Exception {
    SQLException failure = assertThrows(SQLException.class, () -> runWrite(
        "UPDATE audit_event SET outcome = 'DENIED' WHERE event_id = ?"));

    assertTrue(failure.getMessage().contains(DENY_UPDATE));
    assertEquals("SUCCESS", readOutcome());
    assertEquals(1, rowCount());
  }

  @Test
  void elevatedSessionDeleteIsDeniedAndRowIsKept() throws Exception {
    SQLException failure = assertThrows(SQLException.class, () -> runWrite(
        "DELETE FROM audit_event WHERE event_id = ?"));

    assertTrue(failure.getMessage().contains(DENY_DELETE));
    assertEquals(1, rowCount());
  }

  @Test
  void bothDenialTriggersAreInstalled() throws Exception {
    try (Connection conn = open();
        Statement stmt = conn.createStatement();
        ResultSet rows = stmt.executeQuery("SELECT trigger_name FROM information_schema.triggers"
            + " WHERE event_object_table = 'audit_event' ORDER BY trigger_name")) {
      assertTrue(rows.next());
      assertEquals("trg_audit_event_no_delete", rows.getString(1));
      assertTrue(rows.next());
      assertEquals("trg_audit_event_no_update", rows.getString(1));
    }
  }

  @Test
  void appendStillAcceptedWhileMutationsStayBlocked() throws Exception {
    try (Connection conn = open();
        PreparedStatement insert = conn.prepareStatement("INSERT INTO audit_event"
            + " (event_id, server_ts, occurred_at, church_id, producer_name, event_type,"
            + " actor_id, actor_role, target_type, target_id, category, action,"
            + " source_service, outcome, schema_version, idempotency_key,"
            + " prior_hash, event_hash)"
            + " VALUES (?, NOW(6), NOW(6), 7, 'seed-service', 'seed.event',"
            + " 'actor-1', 'SEED', 'MEMBER', 'member-1', 'DOMAIN', 'member.create',"
            + " 'seed-service', 'SUCCESS', 1, ?, ?, 'seed')")) {
      insert.setString(1, UUID.randomUUID().toString());
      insert.setString(2, "idem-" + UUID.randomUUID());
      insert.setString(3, "prior-" + UUID.randomUUID());
      assertEquals(1, insert.executeUpdate());
    }
  }

  static void flyway(String target) {
    var config = Flyway.configure()
        .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
        .locations("classpath:db/migration");
    if (target != null) {
      config = config.target(MigrationVersion.fromVersion(target));
    }
    config.load().migrate();
  }

  static Connection open() throws SQLException {
    return DriverManager.getConnection(
        MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
  }

  static int runWrite(String sql) throws SQLException {
    try (Connection conn = open();
        PreparedStatement stmt = conn.prepareStatement(sql)) {
      stmt.setString(1, EVENT_ID);
      return stmt.executeUpdate();
    }
  }

  static void insertSeedRow() throws SQLException {
    try (Connection conn = open();
        PreparedStatement insert = conn.prepareStatement("INSERT INTO audit_event"
            + " (event_id, server_ts, occurred_at, church_id, producer_name, event_type,"
            + " actor_id, actor_role, target_type, target_id, category, action,"
            + " source_service, outcome, schema_version, idempotency_key,"
            + " prior_hash, event_hash)"
            + " VALUES (?, NOW(6), NOW(6), 7, 'seed-service', 'seed.event',"
            + " 'actor-1', 'SEED', 'MEMBER', 'member-1', 'DOMAIN', 'member.create',"
            + " 'seed-service', 'SUCCESS', 1, ?, ?, 'seed')")) {
      insert.setString(1, EVENT_ID);
      insert.setString(2, "idem-" + UUID.randomUUID());
      insert.setString(3, "prior-" + UUID.randomUUID());
      assertEquals(1, insert.executeUpdate());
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

  static int rowCount() throws SQLException {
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
}
