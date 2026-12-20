package ledger.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import ledger.AuditLedgerApplication;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// Deploy migration-Job mode: `--migration.only=true` starts the context with
// the web server disabled, applies the Liquibase changelog, closes the
// context, and returns normally (exit 0). The runtime Deployment never uses
// this mode; it runs with Liquibase disabled.
@Testcontainers
class MigrationOnlyModeTest {

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("audit_ledger_migration_only")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @Test
  void migrationOnlyAppliesChangelogWithoutStartingWebServer() throws Exception {
    ConfigurableApplicationContext context = AuditLedgerApplication.run(new String[] {
        "--migration.only=true",
        "--spring.datasource.url=" + MYSQL.getJdbcUrl(),
        "--spring.datasource.username=" + MYSQL.getUsername(),
        "--spring.datasource.password=" + MYSQL.getPassword(),
        "--spring.liquibase.user=" + MYSQL.getUsername(),
        "--spring.liquibase.password=" + MYSQL.getPassword(),
        "--spring.kafka.bootstrap-servers=localhost:19092"
    });

    assertFalse(context.isActive(), "migration-only mode closes the context");
    assertFalse(context instanceof WebApplicationContext,
        "migration-only mode must not start a web server");
    assertTrue(executedChangesets() >= 7,
        "the full V1-V7 changelog must have applied");
  }

  static int executedChangesets() throws Exception {
    try (Connection conn = DriverManager.getConnection(
            MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        Statement stmt = conn.createStatement();
        ResultSet rows = stmt.executeQuery(
            "SELECT COUNT(*) FROM DATABASECHANGELOG WHERE EXECTYPE = 'EXECUTED'")) {
      rows.next();
      return rows.getInt(1);
    }
  }
}
