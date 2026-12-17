package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ledger.config.FlywayMigrationConfig;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.mock.env.MockEnvironment;

/**
 * Proves Flyway authenticates with the migration identity, not the runtime
 * data source user. The runtime role is intentionally DDL-denied (V7), so
 * migrating through it fails with CREATE denied on a clean boot.
 */
class FlywayIdentityTest {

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
    env.setProperty("spring.flyway.user", MIGRATOR);
    env.setProperty("spring.flyway.password", PASSWORD);
    return env;
  }

  @Test
  void flywayUsesMigrationIdentityOverRuntimeUser() {
    Flyway flyway = new FlywayMigrationConfig()
        .flyway(migratorEnv(), runtimeDetails());

    assertEquals(MIGRATOR, flyway.getConfiguration().getUser());
    assertEquals(URL, flyway.getConfiguration().getUrl());
    assertTrue(flyway.getConfiguration().getLocations().length > 0);
    assertEquals("classpath:db/migration",
        flyway.getConfiguration().getLocations()[0].getDescriptor());
  }

  @Test
  void flywayDerivesUrlFromConnectionDetails() {
    Flyway flyway = new FlywayMigrationConfig()
        .flyway(migratorEnv(), runtimeDetails());

    assertEquals(URL, flyway.getConfiguration().getUrl());
    assertEquals(MIGRATOR, flyway.getConfiguration().getUser());
  }

  @Test
  void flywayPrefersExplicitFlywayUrl() {
    MockEnvironment env = migratorEnv();
    env.setProperty("spring.flyway.url",
        "jdbc:mysql://migrator-host:3306/church_audit_ledger_db");
    Flyway flyway = new FlywayMigrationConfig()
        .flyway(env, runtimeDetails());

    assertEquals("jdbc:mysql://migrator-host:3306/church_audit_ledger_db",
        flyway.getConfiguration().getUrl());
  }

  @Test
  void flywayFallsBackToRuntimeIdentityWithoutFlywayProps() {
    Flyway flyway = new FlywayMigrationConfig()
        .flyway(new MockEnvironment(), runtimeDetails());

    assertEquals("audit_app", flyway.getConfiguration().getUser());
    assertEquals(URL, flyway.getConfiguration().getUrl());
  }

  @Test
  void flywayRejectsMissingPassword() {
    MockEnvironment env = new MockEnvironment();
    env.setProperty("spring.flyway.user", MIGRATOR);
    JdbcConnectionDetails details = mock(JdbcConnectionDetails.class);
    when(details.getJdbcUrl()).thenReturn(URL);
    when(details.getUsername()).thenReturn(MIGRATOR);

    IllegalStateException err = assertThrows(IllegalStateException.class,
        () -> new FlywayMigrationConfig().flyway(env, details));

    assertTrue(err.getMessage().contains("spring.flyway.password"));
  }
}
