package ledger.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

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

// V7 must certify the two grant stores no privilege view exposes:
// mysql.proxies_priv (a proxy grant lets the runtime act as root) and
// mysql.procs_priv (EXECUTE on a DEFINER routine can read mysql.user even
// after schema-level EXECUTE is revoked). Both are planted, migrated twice,
// and asserted gone. Red proof: before the fix the migration reports success
// while every assertion here fails.
@Testcontainers
class V7ProxyAndRoutinePrivilegeTest {

  static final String DATABASE = "audit_ledger_v7_proxy_routine";
  static final String RUNTIME = "audit_app";
  static final String RUNTIME_PASSWORD = "rt-" + UUID.randomUUID();
  static final String ROOT_PASSWORD = "test";

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName(DATABASE)
      .withUsername("root")
      .withPassword(ROOT_PASSWORD)
      .withCommand("--log-bin-trust-function-creators=1");

  @BeforeAll
  static void provisionRuntimeAndRoutine() throws Exception {
    execute("CREATE USER IF NOT EXISTS '" + RUNTIME + "'@'%' IDENTIFIED BY '"
        + RUNTIME_PASSWORD + "'"); // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
    // The JDBC identity is root@'%', but the image entrypoint grants the
    // PROXY grant option only to root@'localhost'. The ''@'' wildcard row is
    // what authorizes granting and revoking proxy grants for other accounts.
    MYSQL.execInContainer("mysql", "-uroot", "-p" + ROOT_PASSWORD, "-e",
        "GRANT PROXY ON ''@'' TO 'root'@'%' WITH GRANT OPTION");
    execute("CREATE PROCEDURE leak_credentials() SQL SECURITY DEFINER"
        + " SELECT COUNT(*) FROM mysql.user");
  }

  @Test
  void proxyGrantIsRevokedAndTheSecondRunStaysClean() throws Exception {
    execute("GRANT PROXY ON 'root'@'localhost' TO '" + RUNTIME + "'@'%'");

    migrate();

    assertEquals(0, count("SELECT COUNT(*) FROM mysql.proxies_priv"
        + " WHERE User = '" + RUNTIME + "'"), "the proxy grant must not survive V7");
    assertFalse(grants().contains("PROXY"), "SHOW GRANTS still lists the proxy");
    migrate();
    assertEquals(0, count("SELECT COUNT(*) FROM mysql.proxies_priv"
        + " WHERE User = '" + RUNTIME + "'"), "a second V7 run must stay clean");
  }

  @Test
  void routineGrantIsRevokedAndTheSecondRunStaysClean() throws Exception {
    // WITH GRANT OPTION leaves a Grant-only procs_priv row behind when only
    // the named privilege is revoked, so both revokes must run.
    execute("GRANT EXECUTE ON PROCEDURE " + DATABASE + ".leak_credentials TO '"
        + RUNTIME + "'@'%' WITH GRANT OPTION");

    migrate();

    assertEquals(0, count("SELECT COUNT(*) FROM mysql.procs_priv"
        + " WHERE User = '" + RUNTIME + "'"), "routine-level EXECUTE must not survive V7");
    migrate();
    assertEquals(0, count("SELECT COUNT(*) FROM mysql.procs_priv"
        + " WHERE User = '" + RUNTIME + "'"), "a second V7 run must stay clean");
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

  static String grants() throws SQLException {
    StringBuilder text = new StringBuilder();
    try (Connection conn = open(); Statement stmt = conn.createStatement();
        ResultSet rows = stmt.executeQuery("SHOW GRANTS FOR '" + RUNTIME + "'@'%'")) {
      while (rows.next()) {
        text.append(rows.getString(1)).append('\n');
      }
    }
    return text.toString();
  }

  static Connection open() throws SQLException {
    return DriverManager.getConnection(
        MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
  }
}
