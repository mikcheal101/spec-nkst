package ledger.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// Runtime pod shape: Liquibase is disabled and no migration password is
// provided. The service must start normally; only the deploy migration Job
// enables Liquibase with the migrator identity.
@SpringBootTest(properties = {
    "spring.liquibase.enabled=false",
    "spring.liquibase.password=",
    "spring.jpa.hibernate.ddl-auto=create"
})
@Testcontainers
class LiquibaseDisabledStartupTest {

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("audit_ledger_liquibase_off")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @Autowired
  private JdbcTemplate jdbc;

  @Test
  void liquibaseNeverRunsWhenDisabled() {
    Integer changelogTables = jdbc.queryForObject(
        "SELECT COUNT(*) FROM information_schema.TABLES"
            + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'DATABASECHANGELOG'",
        Integer.class);

    assertEquals(0, changelogTables,
        "no changelog table means Liquibase did not run without credentials");
  }
}
