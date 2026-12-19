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

// GRANT OPTION is state of its own: revoking the last named privilege leaves
// mysql.db.Grant_priv (and the table-level Grant flag) set, and the privilege
// views then report it only as USAGE. V7 must revoke it before its blind
// grant-then-revoke pair, must not skip a grant-option-only global account,
// and must keep the runtime's table-level SELECT/INSERT afterwards.
@Testcontainers
class V7GrantOptionTest {

  static final String DATABASE = "audit_ledger_v7_grant_option";
  static final String RUNTIME = "audit_app";
  static final String RUNTIME_PASSWORD = "rt-" + UUID.randomUUID();
  static final String GRANTEE = "'''audit_app''@''%'''";

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName(DATABASE)
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @BeforeAll
  static void migrateWithRuntimeAccount() throws Exception {
    execute("CREATE USER IF NOT EXISTS '" + RUNTIME + "'@'%' IDENTIFIED BY '"
        + RUNTIME_PASSWORD + "'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
    migrate();
  }

  @Test
  void schemaGrantOptionIsRevokedBeforeTheBlindPair() throws Exception {
    execute("GRANT ALTER ON `" + DATABASE + "`.* TO '" + RUNTIME
        + "'@'%' WITH GRANT OPTION"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
    migrate();

    assertEquals(0, count("SELECT COUNT(*) FROM mysql.db WHERE User = '" + RUNTIME
        + "' AND Db = '" + DATABASE + "' AND Grant_priv = 'Y'"),
        "schema GRANT OPTION must not survive the named revokes");
    assertEquals(0, count("SELECT COUNT(*) FROM information_schema.SCHEMA_PRIVILEGES"
        + " WHERE TABLE_SCHEMA = DATABASE() AND GRANTEE = " + GRANTEE
        + " AND IS_GRANTABLE = 'YES'"));
  }

  @Test
  void tableGrantOptionIsRevokedAndReadAppendRemain() throws Exception {
    execute("GRANT SELECT ON audit_event TO '" + RUNTIME
        + "'@'%' WITH GRANT OPTION"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
    migrate();

    assertEquals(0, count("SELECT COUNT(*) FROM mysql.tables_priv WHERE User = '"
        + RUNTIME + "' AND Db = '" + DATABASE + "' AND Table_name = 'audit_event'"
        + " AND FIND_IN_SET('Grant', Table_priv) > 0"),
        "table GRANT OPTION must be removed too");
    assertEquals(2, count("SELECT COUNT(*) FROM information_schema.TABLE_PRIVILEGES"
        + " WHERE TABLE_SCHEMA = DATABASE() AND GRANTEE = " + GRANTEE
        + " AND TABLE_NAME = 'audit_event' AND PRIVILEGE_TYPE IN ('SELECT', 'INSERT')"),
        "read and append stay");
  }

  @Test
  void globalGrantOptionWithoutNamedPrivilegeIsRevoked() throws Exception {
    execute("GRANT USAGE ON *.* TO '" + RUNTIME + "'@'%' WITH GRANT OPTION");
    migrate();

    assertEquals(0, count("SELECT COUNT(*) FROM mysql.user WHERE User = '" + RUNTIME
        + "' AND Host = '%' AND Grant_priv = 'Y'"),
        "a grant-option-only account must not be invisible");
    assertEquals(0, count("SELECT COUNT(*) FROM information_schema.USER_PRIVILEGES"
        + " WHERE GRANTEE = " + GRANTEE + " AND IS_GRANTABLE = 'YES'"));
  }

  @Test
  void dynamicGlobalPrivilegeWithGrantOptionLeavesNoStaleRow() throws Exception {
    // Red proof: revoking GRANT OPTION before the named dynamic privilege
    // leaves USER_PRIVILEGES reporting SYSTEM_USER / IS_GRANTABLE = YES even
    // though mysql.global_grants is empty, so the V7 post-check trips.
    execute("GRANT SYSTEM_USER ON *.* TO '" + RUNTIME + "'@'%' WITH GRANT OPTION");
    migrate();

    assertEquals(0, count("SELECT COUNT(*) FROM mysql.global_grants WHERE User = '"
        + RUNTIME + "' AND Priv = 'SYSTEM_USER'"), "the named revoke removes the grant");
    assertEquals(0, count("SELECT COUNT(*) FROM information_schema.USER_PRIVILEGES"
        + " WHERE GRANTEE = " + GRANTEE
        + " AND (PRIVILEGE_TYPE <> 'USAGE' OR IS_GRANTABLE = 'YES')"),
        "no stale grantable row may survive");
    // A second V7 run must not trip over metadata left by the first.
    migrate();
  }

  @Test
  void columnGrantOptionOnAnotherTableIsRevoked() throws Exception {
    // The fixed target loop only covers the two ledger tables; a column
    // grant WITH GRANT OPTION on any other table stores its grant option in
    // mysql.tables_priv, so V7 must clear table GRANT OPTION schema-wide.
    execute("CREATE TABLE IF NOT EXISTS v7_side_table (id INT, note VARCHAR(32))");
    execute("GRANT SELECT (note) ON v7_side_table TO '" + RUNTIME + "'@'%' WITH GRANT OPTION");
    migrate();

    assertEquals(0, count("SELECT COUNT(*) FROM information_schema.COLUMN_PRIVILEGES"
        + " WHERE TABLE_SCHEMA = DATABASE() AND GRANTEE = " + GRANTEE
        + " AND IS_GRANTABLE = 'YES'"),
        "a column-only GRANT OPTION must not persist silently");
    assertEquals(0, count("SELECT COUNT(*) FROM mysql.tables_priv WHERE User = '"
        + RUNTIME + "' AND Db = '" + DATABASE + "' AND Table_name = 'v7_side_table'"
        + " AND FIND_IN_SET('Grant', Table_priv) > 0"));
  }

  static void migrate() {
    LedgerSchema.migrate(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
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
