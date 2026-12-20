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

// V7 must remove excess schema privileges while running as the MIGRATION
// identity, not root. The production migrator holds schema-scoped ALL plus
// GRANT OPTION, so information_schema.SCHEMA_PRIVILEGES hides audit_app's
// grants from it. The old cursor-driven procedure therefore revoked nothing
// and still passed; the blind grant-then-revoke procedure removes what it can
// grant and verifies the revoke settles.
// Red proof: with the old procedure (and root pre-granting UPDATE, DELETE,
// DROP to audit_app) the assertion below finds three rows. After the fix it
// finds none while SELECT/INSERT stay.
@Testcontainers
class V7MigrationIdentityTest {

  static final String DATABASE = "audit_ledger_v7_identity";
  static final String MIGRATOR = "audit_migrator";
  static final String MIGRATOR_PASSWORD = "mig-" + UUID.randomUUID();
  static final String RUNTIME = "audit_app";
  static final String RUNTIME_PASSWORD = "rt-" + UUID.randomUUID();
  static final String RUNTIME_ACCOUNT = "'''audit_app''@''%'''";

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName(DATABASE)
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @BeforeAll
  static void provisionMigrateAndPreGrant() throws Exception {
    try (Connection conn = root(); Statement stmt = conn.createStatement()) {
      // Same provisioning shape as MigrationDelegationTest: the image
      // entrypoint row without GRANT OPTION plus the audit-db init rows.
      stmt.execute("CREATE USER IF NOT EXISTS '" + MIGRATOR + "'@'%' IDENTIFIED BY '" + MIGRATOR_PASSWORD + "'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      stmt.execute("GRANT ALL PRIVILEGES ON `" + escapedDb() + "`.* TO '" + MIGRATOR + "'@'%'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      stmt.execute("CREATE USER IF NOT EXISTS '" + RUNTIME + "'@'%' IDENTIFIED BY '" + RUNTIME_PASSWORD + "'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      stmt.execute("GRANT SELECT ON " + DATABASE + ".* TO '" + RUNTIME + "'@'%'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      stmt.execute("GRANT ALL PRIVILEGES ON " + DATABASE + ".* TO '" + MIGRATOR + "'@'%' WITH GRANT OPTION"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      stmt.execute("GRANT ALL PRIVILEGES ON `" + escapedDb() + "`.* TO '" + MIGRATOR + "'@'%' WITH GRANT OPTION"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      stmt.execute("GRANT CREATE ROLE ON *.* TO '" + MIGRATOR + "'@'%'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
      // Pre-existing excess DDL that only root can see.
      stmt.execute("GRANT UPDATE, DELETE, DROP ON `" + escapedDb() + "`.* TO '" + RUNTIME + "'@'%'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
    }
    LedgerSchema.migrate(MYSQL.getJdbcUrl(), MIGRATOR, MIGRATOR_PASSWORD);
  }

  @Test
  void excessSchemaPrivilegesAreGoneAfterMigratorRun() throws Exception {
    assertEquals(0, deniedPrivileges(RUNTIME_ACCOUNT, "SCHEMA_PRIVILEGES"),
        "V7 must remove schema DDL even when the migrator cannot read it");
    assertEquals(0, deniedPrivileges(RUNTIME_ACCOUNT, "TABLE_PRIVILEGES"),
        "V7 must remove table DDL even when the migrator cannot read it");
  }

  @Test
  void runtimeKeepsReadAndAppend() throws Exception {
    try (Connection conn = root(); Statement stmt = conn.createStatement();
        ResultSet rows = stmt.executeQuery(
            "SELECT COUNT(*) FROM information_schema.TABLE_PRIVILEGES"
                + " WHERE TABLE_SCHEMA = DATABASE() AND GRANTEE = " + RUNTIME_ACCOUNT
                + " AND TABLE_NAME = 'audit_event' AND PRIVILEGE_TYPE IN ('SELECT', 'INSERT')")) {
      rows.next();
      assertEquals(2, rows.getInt(1));
    }
  }

  @Test
  void schemaScopedMigratorSkipsProxyAndRoutineStoresCleanly() throws Exception {
    // mysql.proxies_priv and mysql.procs_priv are unreadable to a schema-scoped
    // migrator (1142), so the V7 blocks skip instead of failing. The skip is a
    // documented residual: both grants survive a successful, repeatable run.
    // The JDBC identity is root@'%', but the image entrypoint grants the PROXY
    // grant option only to root@'localhost'; the ''@'' wildcard row is what
    // authorizes granting proxy grants for other accounts.
    MYSQL.execInContainer("mysql", "-uroot", "-ptest", "-e",
        "GRANT PROXY ON ''@'' TO 'root'@'%' WITH GRANT OPTION");
    try (Connection conn = root(); Statement stmt = conn.createStatement()) {
      stmt.execute("CREATE PROCEDURE leak_credentials() SQL SECURITY DEFINER"
          + " SELECT COUNT(*) FROM mysql.user");
      stmt.execute("GRANT PROXY ON 'root'@'localhost' TO '" + RUNTIME + "'@'%'");
      stmt.execute("GRANT EXECUTE ON PROCEDURE " + DATABASE
          + ".leak_credentials TO '" + RUNTIME + "'@'%'");
    }

    LedgerSchema.migrate(MYSQL.getJdbcUrl(), MIGRATOR, MIGRATOR_PASSWORD);
    LedgerSchema.migrate(MYSQL.getJdbcUrl(), MIGRATOR, MIGRATOR_PASSWORD);

    assertEquals(1, rootCount("SELECT COUNT(*) FROM mysql.proxies_priv"
        + " WHERE User = '" + RUNTIME + "' AND Proxied_user = 'root'"),
        "documented residual: a schema-scoped migrator cannot revoke proxy grants");
    assertEquals(1, rootCount("SELECT COUNT(*) FROM mysql.procs_priv"
        + " WHERE User = '" + RUNTIME + "' AND Routine_name = 'leak_credentials'"),
        "documented residual: a schema-scoped migrator cannot revoke routine grants");
  }

  static int rootCount(String sql) throws SQLException {
    try (Connection conn = root(); Statement stmt = conn.createStatement();
        ResultSet rows = stmt.executeQuery(sql)) {
      rows.next();
      return rows.getInt(1);
    }
  }

  static int deniedPrivileges(String grantee, String view) throws SQLException {
    try (Connection conn = root(); Statement stmt = conn.createStatement();
        ResultSet rows = stmt.executeQuery(
            "SELECT COUNT(*) FROM information_schema." + view
                + " WHERE TABLE_SCHEMA = DATABASE() AND GRANTEE = " + grantee
                + " AND PRIVILEGE_TYPE NOT IN ('SELECT', 'INSERT')")) {
      rows.next();
      return rows.getInt(1);
    }
  }

  static String escapedDb() {
    return DATABASE.replace("_", "\\_");
  }

  static Connection root() throws SQLException {
    return DriverManager.getConnection(
        MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
  }
}
