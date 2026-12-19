package ledger.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.liquibase.autoconfigure.LiquibaseConnectionDetails;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Supplies Liquibase with the migration identity, never the runtime identity.
 *
 * <p>The Liquibase starter owns the {@code SpringLiquibase} bean, the
 * changelog wiring, and the ordering that makes JPA wait for migration. The
 * one rule properties cannot express is this module's identity contract:
 * blank {@code spring.liquibase.url/user} fall back to the runtime data
 * source, while a missing password fails closed. Boot treats a blank URL as a
 * real (empty) URL, so this small {@link LiquibaseConnectionDetails} keeps the
 * documented behavior.</p>
 *
 * <p>The runtime role is intentionally DDL-denied by V7, so migrating through
 * it fails with CREATE denied on a clean boot. Deployment always sets the
 * migrator identity; the fallback can never escalate privilege.</p>
 *
 * <p>The whole configuration backs off when Liquibase is disabled
 * ({@code spring.liquibase.enabled=false}): the runtime pod starts without
 * migration credentials, and only the deploy migration Job (which enables
 * Liquibase and supplies the migrator identity) runs the changelog.</p>
 */
@Configuration
@ConditionalOnProperty(name = "spring.liquibase.enabled", havingValue = "true",
    matchIfMissing = true)
public class LiquibaseMigrationConfig {

  /**
   * Resolves migration coordinates from {@code spring.liquibase.*} first,
   * falling back to the JDBC connection details (Testcontainers in tests,
   * the runtime data source in deployment). A missing password fails closed.
   *
   * @param env resolves the liquibase properties
   * @param connectionDetails runtime JDBC coordinates (fallback)
   * @return migration connection details for the Liquibase starter
   */
  @Bean
  @ConditionalOnMissingBean(LiquibaseConnectionDetails.class)
  public LiquibaseConnectionDetails liquibaseConnectionDetails(
      Environment env, JdbcConnectionDetails connectionDetails) {
    String url = firstPresent(env.getProperty("spring.liquibase.url"),
        connectionDetails.getJdbcUrl());
    String user = firstPresent(env.getProperty("spring.liquibase.user"),
        connectionDetails.getUsername());
    String password = firstPresent(env.getProperty("spring.liquibase.password"),
        connectionDetails.getPassword());
    require("spring.liquibase.url", url);
    require("spring.liquibase.user", user);
    require("spring.liquibase.password", password);
    return new MigrationCoordinates(url, user, password);
  }

  private static String firstPresent(String primary, String fallback) {
    if (primary != null && !primary.isBlank()) {
      return primary;
    }
    return fallback;
  }

  private static void require(String name, String value) {
    if (value == null || value.isBlank()) {
      throw new IllegalStateException(name + " must be configured");
    }
  }

  /** Immutable migration identity handed to the Liquibase starter. */
  private record MigrationCoordinates(String url, String user, String password)
      implements LiquibaseConnectionDetails {

    @Override
    public String getJdbcUrl() {
      return url;
    }

    @Override
    public String getUsername() {
      return user;
    }

    @Override
    public String getPassword() {
      return password;
    }
  }
}
