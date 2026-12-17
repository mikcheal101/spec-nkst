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
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// V2 clean-boot regression. Compose provisions the migration identity twice:
// the image entrypoint grants ALL on the LIKE-escaped database name without
// GRANT OPTION, and the audit-db init adds WITH GRANT OPTION rows (including
// an upgrade of that escaped spelling). With only the first two rows present,
// MySQL 8.0 denies table-scope GRANT/REVOKE to the migration identity (1142),
// which blocked V2 on clean boot. V2/V5/V7 also name the runtime USER
// 'audit_app'@'%' explicitly so the append grant cannot land on a role.
// This test replays that provisioning, migrates as the migration identity,
// and proves the runtime user can append but cannot mutate.
@Testcontainers
class MigrationDelegationTest {

  static final String DATABASE = "audit_ledger_migdeleg";
  static final String MIGRATOR = "audit_migrator";
  static final String MIGRATOR_PASSWORD = "mig-" + UUID.randomUUID();
  static final String RUNTIME = "audit_app";

  static final String RUNTIME_PASSWORD = "rt-" + UUID.randomUUID();
  static final String EVENT_ID = UUID.randomUUID().toString();

  static int appliedMigrations;

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName(DATABASE)
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @BeforeAll
  static void provisionAndMigrate() throws Exception {
    try (Connection conn = root(); Statement stmt = conn.createStatement()) {
      // Test-only provisioning with fixed identifiers. The image entrypoint
      // would create the migration user with an ALL row on the LIKE-escaped
      // database name and no GRANT OPTION; the statements below replay that
      // row plus the audit-db init rows (WITH GRANT OPTION upgrade included).
      stmt.execute("CREATE USER IF NOT EXISTS '" + MIGRATOR + "'@'%' IDENTIFIED BY '" + MIGRATOR_PASSWORD + "'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      stmt.execute("GRANT ALL PRIVILEGES ON `" + escapedDb() + "`.* TO '" + MIGRATOR + "'@'%'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      stmt.execute("GRANT ALL PRIVILEGES ON `" + escapedDb() + "`.* TO '" + MIGRATOR + "'@'%'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      stmt.execute("CREATE USER IF NOT EXISTS '" + RUNTIME + "'@'%' IDENTIFIED BY '" + RUNTIME_PASSWORD + "'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      stmt.execute("GRANT SELECT ON " + DATABASE + ".* TO '" + RUNTIME + "'@'%'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      stmt.execute("GRANT ALL PRIVILEGES ON " + DATABASE + ".* TO '" + MIGRATOR + "'@'%' WITH GRANT OPTION"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      stmt.execute("GRANT ALL PRIVILEGES ON `" + escapedDb() + "`.* TO '" + MIGRATOR + "'@'%' WITH GRANT OPTION"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      stmt.execute("GRANT CREATE ROLE ON *.* TO '" + MIGRATOR + "'@'%'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
    }
    appliedMigrations = Flyway.configure()
        .dataSource(MYSQL.getJdbcUrl(), MIGRATOR, MIGRATOR_PASSWORD)
        .locations("classpath:db/migration")
        .load()
        .migrate()
        .migrationsExecuted;
  }

  @Test
  void allSevenMigrationsApplyAsMigrationIdentity() {
    assertEquals(7, appliedMigrations);
  }

  @Test
  void appendGrantLandsOnRuntimeUser() throws Exception {
    List<String> grants = new ArrayList<>();
    try (Connection conn = root();
        Statement stmt = conn.createStatement();
        ResultSet rows = stmt.executeQuery(
            "SHOW GRANTS FOR '" + RUNTIME + "'@'%'")) { // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      while (rows.next()) {
        grants.add(rows.getString(1));
      }
    }
    assertTrue(grants.stream().anyMatch(grant -> grant.contains("SELECT")));
    assertTrue(grants.stream().anyMatch(
        grant -> grant.contains("INSERT") && grant.contains("audit_event")),
        "expected a table INSERT grant on audit_event for the runtime user");
    for (String grant : grants) {
      assertTrue(!grant.contains("UPDATE") && !grant.contains("DELETE")
          && !grant.contains("DROP"), "unexpected grant: " + grant);
    }
  }

  @Test
  void runtimeUserCanAppendButCannotMutate() throws Exception {
    try (Connection conn = runtime();
        PreparedStatement insert = conn.prepareStatement(insertSql())) {
      insert.setString(1, EVENT_ID);
      insert.setString(2, "idem-" + UUID.randomUUID());
      insert.setString(3, "prior-" + UUID.randomUUID());
      assertEquals(1, insert.executeUpdate());
    }
    assertThrows(SQLException.class,
        () -> runAsRuntime("UPDATE audit_event SET outcome = 'DENIED' WHERE event_id = ?"));
    assertEquals(1, rowCountAsRoot());
  }

  static String escapedDb() {
    return DATABASE.replace("_", "\\_");
  }

  static Connection root() throws SQLException {
    return DriverManager.getConnection(
        MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
  }

  static Connection runtime() throws SQLException {
    return DriverManager.getConnection(
        MYSQL.getJdbcUrl(), RUNTIME, RUNTIME_PASSWORD);
  }

  static void runAsRuntime(String sql) throws SQLException {
    try (Connection conn = runtime();
        PreparedStatement stmt = conn.prepareStatement(sql)) {
      stmt.setString(1, EVENT_ID);
      stmt.executeUpdate();
    }
  }

  static int rowCountAsRoot() throws SQLException {
    try (Connection conn = root();
        PreparedStatement query = conn.prepareStatement(
            "SELECT COUNT(*) FROM audit_event WHERE event_id = ?")) {
      query.setString(1, EVENT_ID);
      try (ResultSet rows = query.executeQuery()) {
        rows.next();
        return rows.getInt(1);
      }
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
}
