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

// V7 verification scope: global grants, role-held grants, and table/column
// grants must not survive the procedure. Root migrates, so every level is
// visible and revocable; the deny list covers everything except SELECT and
// INSERT on the ledger.
@Testcontainers
class V7EffectivePrivilegeTest {

  static final String DATABASE = "audit_ledger_v7_effective";
  static final String RUNTIME = "'''audit_app''@''%'''";
  static final String ROLE = "'''v7_privileged_role''@''%'''";
  static final String RUNTIME_PASSWORD = "rt-" + UUID.randomUUID();

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName(DATABASE)
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @BeforeAll
  static void migrateThenGrantEverything() throws Exception {
    try (Connection conn = open(); Statement stmt = conn.createStatement()) {
      stmt.execute("CREATE USER IF NOT EXISTS 'audit_app'@'%' IDENTIFIED BY '" + RUNTIME_PASSWORD + "'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
    }
    LedgerSchema.migrate(MYSQL.getJdbcUrl(), user(), password(), LedgerSchema.UP_TO_V6.split(","));
    try (Connection conn = open(); Statement stmt = conn.createStatement()) {
      stmt.execute("CREATE ROLE IF NOT EXISTS 'v7_privileged_role'");
      stmt.execute("GRANT ALTER ON `" + DATABASE + "`.* TO 'v7_privileged_role'");
      stmt.execute("GRANT 'v7_privileged_role' TO 'audit_app'@'%'");
      stmt.execute("GRANT UPDATE ON *.* TO 'audit_app'@'%'");
      // A legacy GRANT ALL ON *.* shape: global SELECT/INSERT are extra
      // read/write on every schema (including mysql.*), never required.
      stmt.execute("GRANT SELECT, INSERT ON *.* TO 'audit_app'@'%'");
      stmt.execute("GRANT CREATE ROUTINE, EVENT, EXECUTE, LOCK TABLES ON `" + DATABASE + "`.* TO 'audit_app'@'%'");
      stmt.execute("GRANT UPDATE ON audit_event TO 'audit_app'@'%'");
    }
    LedgerSchema.migrate(MYSQL.getJdbcUrl(), user(), password());
  }

  @Test
  void noSchemaPrivilegeRemainsForRuntimeOrRole() throws Exception {
    assertEquals(0, count("SELECT COUNT(*) FROM information_schema.SCHEMA_PRIVILEGES"
        + " WHERE TABLE_SCHEMA = DATABASE()"
        + " AND GRANTEE IN (" + RUNTIME + ", " + ROLE + ")"
        + " AND PRIVILEGE_TYPE <> 'USAGE'"),
        "schema-wide SELECT/INSERT are as unnecessary as schema DDL");
  }

  @Test
  void noGlobalPrivilegeRemainsForRuntime() throws Exception {
    assertEquals(0, count("SELECT COUNT(*) FROM information_schema.USER_PRIVILEGES"
        + " WHERE GRANTEE = " + RUNTIME
        + " AND PRIVILEGE_TYPE <> 'USAGE'"),
        "every global privilege, including SELECT/INSERT and dynamic ones, is removed");
  }

  @Test
  void noDeniedTableOrColumnPrivilegeRemains() throws Exception {
    assertEquals(0, count("SELECT COUNT(*) FROM information_schema.TABLE_PRIVILEGES"
        + " WHERE TABLE_SCHEMA = DATABASE() AND GRANTEE IN (" + RUNTIME + ", " + ROLE + ")"
        + " AND PRIVILEGE_TYPE NOT IN ('SELECT', 'INSERT')"));
    assertEquals(0, count("SELECT COUNT(*) FROM information_schema.COLUMN_PRIVILEGES"
        + " WHERE TABLE_SCHEMA = DATABASE() AND GRANTEE IN (" + RUNTIME + ", " + ROLE + ")"
        + " AND PRIVILEGE_TYPE NOT IN ('SELECT', 'INSERT')"));
  }

  static int count(String sql) throws SQLException {
    try (Connection conn = open(); Statement stmt = conn.createStatement();
        ResultSet rows = stmt.executeQuery(sql)) {
      rows.next();
      return rows.getInt(1);
    }
  }

  static Connection open() throws SQLException {
    return DriverManager.getConnection(MYSQL.getJdbcUrl(), user(), password());
  }

  static String user() {
    return MYSQL.getUsername();
  }

  static String password() {
    return MYSQL.getPassword();
  }
}
