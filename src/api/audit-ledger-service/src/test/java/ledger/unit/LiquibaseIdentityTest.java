package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ledger.config.LiquibaseMigrationConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.liquibase.autoconfigure.LiquibaseConnectionDetails;
import org.springframework.mock.env.MockEnvironment;

/**
 * Proves Liquibase authenticates with the migration identity, not the runtime
 * data source user. The runtime role is intentionally DDL-denied (V7), so
 * migrating through it fails with CREATE denied on a clean boot.
 */
class LiquibaseIdentityTest {

  private static final String URL =
      "jdbc:mysql://localhost:3311/church_audit_ledger_db";
  private static final String MIGRATOR = "audit_migrator";
  private static final String PASSWORD = "test-only-password";

  private static JdbcConnectionDetails runtimeDetails() {
    JdbcConnectionDetails details = mock(JdbcConnectionDetails.class);
    when(details.getJdbcUrl()).thenReturn(URL);
    when(details.getUsername()).thenReturn("audit_app");
    when(details.getPassword()).thenReturn("runtime-only");
    return details;
  }

  private static MockEnvironment migratorEnv() {
    MockEnvironment env = new MockEnvironment();
    env.setProperty("spring.liquibase.user", MIGRATOR);
    env.setProperty("spring.liquibase.password", PASSWORD);
    return env;
  }

  private static LiquibaseConnectionDetails details(MockEnvironment env,
      JdbcConnectionDetails runtime) {
    return new LiquibaseMigrationConfig().liquibaseConnectionDetails(env, runtime);
  }

  @Test
  void liquibaseUsesMigrationIdentityOverRuntimeUser() {
    LiquibaseConnectionDetails details = details(migratorEnv(), runtimeDetails());

    assertEquals(MIGRATOR, details.getUsername());
    assertEquals(URL, details.getJdbcUrl());
  }

  @Test
  void liquibaseDerivesUrlFromConnectionDetails() {
    LiquibaseConnectionDetails details = details(migratorEnv(), runtimeDetails());

    assertEquals(URL, details.getJdbcUrl());
    assertEquals(MIGRATOR, details.getUsername());
  }

  @Test
  void liquibasePrefersExplicitLiquibaseUrl() {
    MockEnvironment env = migratorEnv();
    env.setProperty("spring.liquibase.url",
        "jdbc:mysql://migrator-host:3306/church_audit_ledger_db");

    assertEquals("jdbc:mysql://migrator-host:3306/church_audit_ledger_db",
        details(env, runtimeDetails()).getJdbcUrl());
  }

  @Test
  void liquibaseFallsBackToRuntimeIdentityWithoutLiquibaseProps() {
    LiquibaseConnectionDetails details =
        details(new MockEnvironment(), runtimeDetails());

    assertEquals("audit_app", details.getUsername());
    assertEquals(URL, details.getJdbcUrl());
  }

  @Test
  void liquibaseRejectsMissingPassword() {
    MockEnvironment env = new MockEnvironment();
    env.setProperty("spring.liquibase.user", MIGRATOR);
    JdbcConnectionDetails runtime = mock(JdbcConnectionDetails.class);
    when(runtime.getJdbcUrl()).thenReturn(URL);
    when(runtime.getUsername()).thenReturn(MIGRATOR);

    IllegalStateException err = assertThrows(IllegalStateException.class,
        () -> details(env, runtime));

    assertTrue(err.getMessage().contains("spring.liquibase.password"));
  }
}
