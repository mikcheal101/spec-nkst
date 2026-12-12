package contrib.config;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Runs versioned Flyway migrations before JPA boots.
 *
 * <p>Spring Boot 4 ships no Flyway autoconfiguration, so
 * {@code spring.flyway.*} properties alone run nothing. This class
 * wires the two beans Boot 3 used to provide: a {@code Flyway} bean
 * that migrates on init, plus ordering that forces the entity manager
 * factory to wait for migration. Without the ordering the server fails
 * schema validation with a missing table on first boot.</p>
 */
@Configuration
public class FlywayMigrationConfig {

  /**
   * Builds and migrates the contributions schema from versioned scripts.
   *
   * @param dataSource the contributions MySQL data source
   * @return the migrated Flyway instance
   */
  @Bean(initMethod = "migrate")
  public Flyway flyway(DataSource dataSource) {
    return Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .validateOnMigrate(true)
        .load();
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
