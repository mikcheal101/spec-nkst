package ledger.config;

import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Runs versioned Flyway migrations before JPA boots.
 *
 * <p>Spring Boot 4 ships no Flyway autoconfiguration, so
 * {@code spring.flyway.*} properties alone run nothing. This class
 * wires the two beans Boot 3 used to provide: a {@code Flyway} bean
 * that migrates on init, plus ordering that forces the entity manager
 * factory to wait for migration. Without the ordering the server fails
 * schema validation with a missing table on first boot.</p>
 *
 * <p>Flyway authenticates with the migration identity, not the runtime
 * JPA data source. The runtime role is intentionally DDL-denied by V7,
 * so migrating through it fails with CREATE denied on a clean boot.</p>
 */
@Configuration
public class FlywayMigrationConfig {

  /**
   * Builds and migrates the ledger schema from versioned scripts.
   *
   * <p>Coordinates resolve from {@code spring.flyway.url/user/password}
   * first, falling back to the JDBC connection details (Testcontainers
   * in contract tests, the datasource properties in deployment).
   * Deployment compose files always set the migrator identity, so the
   * fallback never fires there. The fallback can only equal the
   * runtime identity, never escalate: a misconfigured deployment still
   * fails loudly at the database instead of migrating silently under
   * the wrong user. A missing password fails closed here.</p>
   *
   * @param env resolves the flyway properties
   * @param connectionDetails runtime JDBC coordinates (fallback)
   * @return the migrated Flyway instance
   */
  @Bean(initMethod = "migrate")
  public Flyway flyway(Environment env, JdbcConnectionDetails connectionDetails) {
    String url = firstPresent(env.getProperty("spring.flyway.url"),
        connectionDetails.getJdbcUrl());
    String user = firstPresent(env.getProperty("spring.flyway.user"),
        connectionDetails.getUsername());
    String password = firstPresent(env.getProperty("spring.flyway.password"),
        connectionDetails.getPassword());
    require("spring.flyway.url", url);
    require("spring.flyway.user", user);
    require("spring.flyway.password", password);
    return Flyway.configure()
        .dataSource(url, user, password)
        .locations("classpath:db/migration")
        .validateOnMigrate(true)
        .load();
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

  /**
   * Forces the entity manager factory to wait for Flyway.
   *
   * @return post processor that adds the dependency
   */
  @Bean
  public static BeanFactoryPostProcessor entityManagerDependsOnFlyway() {
    return beanFactory -> {
      if (beanFactory.containsBeanDefinition("entityManagerFactory")) {
        var definition = beanFactory.getBeanDefinition("entityManagerFactory");
        String[] dependsOn = definition.getDependsOn();
        String[] next = dependsOn == null ? new String[] {"flyway"}
            : java.util.Arrays.copyOf(dependsOn, dependsOn.length + 1);
        if (dependsOn != null) {
          next[dependsOn.length] = "flyway";
        }
        definition.setDependsOn(next);
      }
    };
  }
}
