package ledger.integration;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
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

import static java.util.Objects.requireNonNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// T134 [US3]: deterministic rehearsal of the R6-R7 rollback. It replays the
// production provisioning shape (same approach as MigrationDelegationTest),
// migrates V1-V7 as the least-privilege migration identity, captures the
// post-V7 state, then executes Section 2 of db/rollback/R6-R7-rollback.sql as
// that migration identity and proves the rollback restores the pre-V7 table
// grants on audit_event: the runtime USER 'audit_app'@'%' regains UPDATE,
// DELETE, DROP, and the 'audit_writer'/'audit_reader' pure roles regain them
// while keeping their base grants. The rollback is deliberately broad; this
// test only proves the grant mechanics, never the production volume. The
// rehearsal runs in a throwaway Testcontainers schema, so the verified
// compose volume keeps its V1-V7 state.
@Testcontainers
class RollbackRehearsalTest {

  static final String DATABASE = "audit_ledger_rollback";
  static final String MIGRATOR = "audit_migrator";
  static final String MIGRATOR_PASSWORD = "mig-" + UUID.randomUUID();
  static final String RUNTIME = "audit_app";
  static final String RUNTIME_PASSWORD = "rt-" + UUID.randomUUID();
  static final String RUNTIME_ACCOUNT = "'" + RUNTIME + "'@'%'";
  static final String WRITER_ACCOUNT = "'audit_writer'";
  static final String READER_ACCOUNT = "'audit_reader'";

  static int appliedMigrations;
  static List<String> runtimeGrantsBeforeRollback;
  static List<String> runtimeGrantsAfterRollback;
  static List<String> writerGrantsAfterRollback;
  static List<String> readerGrantsAfterRollback;

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName(DATABASE)
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @BeforeAll
  static void migrateThenRehearseRollback() throws Exception {
    provisionProductionShape();
    appliedMigrations = Flyway.configure()
        .dataSource(MYSQL.getJdbcUrl(), MIGRATOR, MIGRATOR_PASSWORD)
        .locations("classpath:db/migration")
        .load()
        .migrate()
        .migrationsExecuted;
    runtimeGrantsBeforeRollback = grants(RUNTIME_ACCOUNT);
    executeRollbackSectionTwo();
    runtimeGrantsAfterRollback = grants(RUNTIME_ACCOUNT);
    writerGrantsAfterRollback = grants(WRITER_ACCOUNT);
    readerGrantsAfterRollback = grants(READER_ACCOUNT);
  }

  @Test
  void allSevenMigrationsApplyAsMigrationIdentity() {
    assertEquals(7, appliedMigrations);
  }

  @Test
  void runtimeUserHoldsNoMutationGrantBeforeRollback() {
    assertFalse(hasMutationGrant(runtimeGrantsBeforeRollback),
        "V7 must leave no UPDATE/DELETE/DROP grant: " + runtimeGrantsBeforeRollback);
  }

  @Test
  void rollbackRestoresMutationGrantOnRuntimeUser() {
    assertTrue(hasMutationGrant(runtimeGrantsAfterRollback),
        "rollback must restore UPDATE, DELETE, DROP on audit_event: "
            + runtimeGrantsAfterRollback);
  }

  @Test
  void rollbackRestoresMutationGrantOnRolesAndKeepsBaseGrants() {
    assertTrue(hasMutationGrant(writerGrantsAfterRollback), "writer: " + writerGrantsAfterRollback);
    assertTrue(hasMutationGrant(readerGrantsAfterRollback), "reader: " + readerGrantsAfterRollback);
    assertTrue(hasTableGrant(writerGrantsAfterRollback, "INSERT"), "writer keeps append");
    assertTrue(hasTableGrant(readerGrantsAfterRollback, "SELECT"), "reader keeps read");
  }

  static void provisionProductionShape() throws SQLException {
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
  }

  static void executeRollbackSectionTwo() throws IOException, SQLException {
    List<String> statements = rollbackSectionTwoStatements();
    assertEquals(3, statements.size(), "Section 2 must hold exactly three grants");
    try (Connection conn = migrator(); Statement stmt = conn.createStatement()) {
      for (String sql : statements) {
        stmt.execute(sql);
      }
    }
  }

  static List<String> rollbackSectionTwoStatements() throws IOException {
    List<String> statements = new ArrayList<>();
    try (InputStream in = requireNonNull(
        RollbackRehearsalTest.class.getResourceAsStream("/db/rollback/R6-R7-rollback.sql"),
        "rollback SQL must be on the test classpath")) {
      for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
        if (line.trim().startsWith("GRANT ")) {
          statements.add(line.trim());
        }
      }
    }
    return statements;
  }

  static List<String> grants(String account) throws SQLException {
    List<String> grants = new ArrayList<>();
    try (Connection conn = root();
        Statement stmt = conn.createStatement();
        ResultSet rows = stmt.executeQuery("SHOW GRANTS FOR " + account)) { // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      while (rows.next()) {
        grants.add(rows.getString(1));
      }
    }
    return grants;
  }

  static boolean hasMutationGrant(List<String> grants) {
    return grants.stream().anyMatch(grant -> grant.contains("UPDATE")
        && grant.contains("DELETE") && grant.contains("DROP")
        && grant.contains("audit_event"));
  }

  static boolean hasTableGrant(List<String> grants, String privilege) {
    return grants.stream().anyMatch(
        grant -> grant.contains(privilege) && grant.contains("audit_event"));
  }

  static String escapedDb() {
    return DATABASE.replace("_", "\\_");
  }

  static Connection root() throws SQLException {
    return DriverManager.getConnection(
        MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
  }

  static Connection migrator() throws SQLException {
    return DriverManager.getConnection(MYSQL.getJdbcUrl(), MIGRATOR, MIGRATOR_PASSWORD);
  }
}
