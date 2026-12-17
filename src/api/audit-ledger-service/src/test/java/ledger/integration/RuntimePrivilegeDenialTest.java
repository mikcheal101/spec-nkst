package ledger.integration;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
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

// T072 [US3]: the runtime identity cannot UPDATE, DELETE, or TRUNCATE the
// ledger (FR-005 style, research D2/D3). TRUNCATE needs DROP in MySQL, so the
// DROP revoke is the TRUNCATE proof and no trigger can mask it.
// Red proof: with V1-V6 applied and an over-privileged runtime grant, TRUNCATE
// succeeds. V7 removes the grant and the same statement is denied.
@Testcontainers
class RuntimePrivilegeDenialTest {

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("audit_ledger_runtime")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  static final String RUNTIME = "audit_app";
  static final String RUNTIME_PASSWORD = "rt-" + UUID.randomUUID();
  static final String EVENT_ID = UUID.randomUUID().toString();

  static boolean truncateSucceededBeforeV7;

  @BeforeAll
  static void proveRedThenMigrate() throws Exception {
    try (Connection conn = root(); Statement stmt = conn.createStatement()) {
      // Test-only DDL with fixed identifiers and no user input.
      stmt.execute("CREATE USER IF NOT EXISTS '" + RUNTIME + "'@'%' IDENTIFIED BY '" + RUNTIME_PASSWORD + "'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      stmt.execute("GRANT SELECT ON audit_ledger_runtime.* TO '" + RUNTIME + "'@'%'");
    }
    flyway("6");
    try (Connection conn = root(); Statement stmt = conn.createStatement()) {
      // Simulates an over-privileged runtime identity with a broad schema grant.
      stmt.execute("GRANT UPDATE, DELETE, DROP ON audit_ledger_runtime.* TO '" + RUNTIME + "'@'%'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      stmt.execute("ALTER USER '" + RUNTIME + "'@'%' ACCOUNT UNLOCK"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
    }
    insertSeedRowAsRoot();
    truncateSucceededBeforeV7 = truncateAsRuntime();
    insertSeedRowAsRoot();
    flyway(null);
  }

  @Test
  void redProofTruncateSucceedsBeforeV7() {
    assertTrue(truncateSucceededBeforeV7,
        "TRUNCATE must succeed while the runtime identity holds DROP");
  }

  @Test
  void truncateIsDeniedAfterV7() throws Exception {
    assertThrows(SQLException.class, RuntimePrivilegeDenialTest::executeTruncate);
    assertEquals(1, rowCountAsRoot(EVENT_ID));
  }

  @Test
  void updateAndDeleteAreDeniedAfterV7() throws Exception {
    assertThrows(SQLException.class,
        () -> runAsRuntime("UPDATE audit_event SET outcome = 'DENIED' WHERE event_id = ?"));
    assertThrows(SQLException.class,
        () -> runAsRuntime("DELETE FROM audit_event WHERE event_id = ?"));
    assertEquals(1, rowCountAsRoot(EVENT_ID));
  }

  @Test
  void runtimeKeepsSelectAndInsert() throws Exception {
    try (Connection conn = runtime();
        PreparedStatement insert = conn.prepareStatement(insertSql())) {
      bindSeed(insert, UUID.randomUUID().toString());
      assertEquals(1, insert.executeUpdate());
      try (Statement stmt = conn.createStatement();
          ResultSet rows = stmt.executeQuery("SELECT COUNT(*) FROM audit_event")) {
        rows.next();
        assertEquals(2, rows.getInt(1));
      }
    }
  }

  @Test
  void runtimeGrantsHoldNoMutationPrivilegeOnTheLedger() throws Exception {
    List<String> grants = new ArrayList<>();
    try (Connection conn = root();
        Statement stmt = conn.createStatement();
        ResultSet rows = stmt.executeQuery(
            "SHOW GRANTS FOR '" + RUNTIME + "'@'%'")) { // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      while (rows.next()) {
        String grant = rows.getString(1);
        if (grant != null) {
          grants.add(grant);
        }
      }
    }
    assertTrue(grants.stream().anyMatch(grant -> grant.contains("SELECT")));
    for (String grant : grants) {
      assertTrue(!grant.contains("UPDATE") && !grant.contains("DELETE")
          && !grant.contains("DROP"), "unexpected grant: " + grant);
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

  static Connection root() throws SQLException {
    return DriverManager.getConnection(
        MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
  }

  static Connection runtime() throws SQLException {
    return DriverManager.getConnection(
        MYSQL.getJdbcUrl(), RUNTIME, RUNTIME_PASSWORD);
  }

  static boolean truncateAsRuntime() throws SQLException {
    try {
      executeTruncate();
      return true;
    } catch (SQLException denied) {
      return false;
    }
  }

  static void executeTruncate() throws SQLException {
    try (Connection conn = runtime(); Statement stmt = conn.createStatement()) {
      stmt.execute("TRUNCATE TABLE audit_event");
    }
  }

  static void runAsRuntime(String sql) throws SQLException {
    try (Connection conn = runtime(); PreparedStatement stmt = conn.prepareStatement(sql)) {
      stmt.setString(1, EVENT_ID);
      stmt.executeUpdate();
    }
  }

  static String insertSql() {
    return "INSERT INTO audit_event"
        + " (event_id, server_ts, occurred_at, church_id, producer_name, event_type,"
        + " actor_id, actor_role, target_type, target_id, category, action,"
        + " source_service, outcome, schema_version, idempotency_key,"
        + " prior_hash, event_hash)"
        + " VALUES (?, NOW(6), NOW(6), 7, 'seed-service', 'seed.event',"
        + " 'actor-1', 'SEED', 'MEMBER', 'member-1', 'DOMAIN', 'member.create',"
        + " 'seed-service', 'SUCCESS', 1, ?, ?, 'seed')";
  }

  static void bindSeed(PreparedStatement insert, String eventId) throws SQLException {
    insert.setString(1, eventId);
    insert.setString(2, "idem-" + UUID.randomUUID());
    insert.setString(3, "prior-" + UUID.randomUUID());
  }

  static void insertSeedRowAsRoot() throws SQLException {
    try (Connection conn = root();
        PreparedStatement insert = conn.prepareStatement(insertSql())) {
      bindSeed(insert, EVENT_ID);
      assertEquals(1, insert.executeUpdate());
    }
  }

  static int rowCountAsRoot(String eventId) throws SQLException {
    try (Connection conn = root();
        PreparedStatement query = conn.prepareStatement(
            "SELECT COUNT(*) FROM audit_event WHERE event_id = ?")) {
      query.setString(1, eventId);
      try (ResultSet rows = query.executeQuery()) {
        rows.next();
        return rows.getInt(1);
      }
    }
  }
}
