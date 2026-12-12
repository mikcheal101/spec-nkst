package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import contrib.config.FlywayMigrationConfig;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;

/** Flyway wiring: the entity manager factory waits for migration only when it exists. */
class FlywayMigrationConfigTest {

  private final FlywayMigrationConfig config = new FlywayMigrationConfig();
  private final ConfigurableListableBeanFactory beanFactory =
      mock(ConfigurableListableBeanFactory.class);

  @Test
  void flywayBuildsConfiguredInstance() {
    assertNotNull(config.flyway(mock(DataSource.class)));
  }

  @Test
  void postProcessorIsReturned() {
    assertNotNull(FlywayMigrationConfig.entityManagerDependsOnFlyway());
  }

  @Test
  void noEntityManagerFactoryLeavesFactoryUntouched() {
    when(beanFactory.containsBeanDefinition("entityManagerFactory")).thenReturn(false);

    FlywayMigrationConfig.entityManagerDependsOnFlyway().postProcessBeanFactory(beanFactory);

    verify(beanFactory, never()).getBeanDefinition("entityManagerFactory");
  }

  @Test
  void nullDependsOnGetsFlywayOnly() {
    BeanDefinition definition = mock(BeanDefinition.class);
    when(beanFactory.containsBeanDefinition("entityManagerFactory")).thenReturn(true);
    when(beanFactory.getBeanDefinition("entityManagerFactory")).thenReturn(definition);
    when(definition.getDependsOn()).thenReturn(null);

    FlywayMigrationConfig.entityManagerDependsOnFlyway().postProcessBeanFactory(beanFactory);

    ArgumentCaptor<String[]> captor = ArgumentCaptor.forClass(String[].class);
    verify(definition).setDependsOn(captor.capture());
    assertArrayEquals(new String[] {"flyway"}, captor.getValue());
  }

  @Test
  void existingDependsOnIsPreservedAndExtended() {
    BeanDefinition definition = mock(BeanDefinition.class);
    when(beanFactory.containsBeanDefinition("entityManagerFactory")).thenReturn(true);
    when(beanFactory.getBeanDefinition("entityManagerFactory")).thenReturn(definition);
    when(definition.getDependsOn()).thenReturn(new String[] {"dataSource"});

    FlywayMigrationConfig.entityManagerDependsOnFlyway().postProcessBeanFactory(beanFactory);

    ArgumentCaptor<String[]> captor = ArgumentCaptor.forClass(String[].class);
    verify(definition).setDependsOn(captor.capture());
    assertArrayEquals(new String[] {"dataSource", "flyway"}, captor.getValue());
  }
}
