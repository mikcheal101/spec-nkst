package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ledger.config.FlywayMigrationConfig;
import ledger.domain.RedactionService;
import ledger.service.RedactionEgressHook;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

// Branch coverage for null guards and Flyway wiring (021-audit-log-ledger).
// No Spring context, no Docker: Flyway.load() never connects, so the
// flyway() bean test runs without a database.
class EgressHookFlywayBranchesTest {

  private final ObjectMapper mapper = new ObjectMapper();
  private final RedactionEgressHook hook =
      new RedactionEgressHook(new RedactionService(), mapper);

  @Test
  void applyNullReturnsNullNode() {
    JsonNode result = hook.apply(null);
    assertNotNull(result);
    assertTrue(result.isNull());
  }

  @Test
  void applyExplicitNullNodeReturnsNullNode() {
    JsonNode result = hook.apply(mapper.nullNode());
    assertNotNull(result);
    assertTrue(result.isNull());
  }

  @Test
  void applyRedactsCopyWithoutMutatingInput() {
    ObjectNode input = mapper.createObjectNode();
    input.put("password", "hunter2");
    input.put("outcome", "success");

    JsonNode result = hook.apply(input);

    assertEquals(RedactionService.REDACTED, result.path("password").asText());
    assertEquals("success", result.path("outcome").asText());
    assertEquals("hunter2", input.path("password").asText());
  }

  @Test
  void fromEventNullReturnsNullNode() {
    JsonNode result = hook.fromEvent(null);
    assertNotNull(result);
    assertTrue(result.isNull());
  }

  @Test
  void singleArgConstructorWiresDefaultMapper() {
    RedactionEgressHook wired = new RedactionEgressHook(new RedactionService());
    assertNotNull(wired);
    assertTrue(wired.apply(null).isNull());
    assertTrue(wired.fromEvent(null).isNull());
  }

  @Test
  void flywayBeanBuildsNonNullWithLedgerLocations() {
    org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails details =
        mock(org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails.class);
    when(details.getJdbcUrl()).thenReturn(
        "jdbc:mysql://localhost:3311/church_audit_ledger_db");
    when(details.getUsername()).thenReturn("audit_app");
    when(details.getPassword()).thenReturn("runtime-only");
    org.springframework.mock.env.MockEnvironment env =
        new org.springframework.mock.env.MockEnvironment();
    env.setProperty("spring.flyway.user", "audit_migrator");
    env.setProperty("spring.flyway.password", "test-only-password");
    Flyway flyway = new FlywayMigrationConfig().flyway(env, details);

    assertNotNull(flyway);
    assertNotNull(flyway.getConfiguration());
    assertEquals("audit_migrator", flyway.getConfiguration().getUser());
    assertEquals(1, flyway.getConfiguration().getLocations().length);
    assertEquals("classpath:db/migration",
        flyway.getConfiguration().getLocations()[0].getDescriptor());
    assertTrue(flyway.getConfiguration().isValidateOnMigrate());
  }

  @Test
  void postProcessorAddsFlywayDependsOnWhenAbsent() {
    BeanDefinition definition = mock(BeanDefinition.class);
    when(definition.getDependsOn()).thenReturn(null);
    ConfigurableListableBeanFactory factory = factoryWith(definition);

    FlywayMigrationConfig.entityManagerDependsOnFlyway()
        .postProcessBeanFactory(factory);

    verify(definition).setDependsOn(new String[] {"flyway"});
  }

  @Test
  void postProcessorAppendsFlywayToExistingDependsOn() {
    BeanDefinition definition = mock(BeanDefinition.class);
    when(definition.getDependsOn()).thenReturn(new String[] {"other"});
    ConfigurableListableBeanFactory factory = factoryWith(definition);

    FlywayMigrationConfig.entityManagerDependsOnFlyway()
        .postProcessBeanFactory(factory);

    verify(definition).setDependsOn(new String[] {"other", "flyway"});
  }

  @Test
  void postProcessorNoOpsWhenEntityManagerFactoryAbsent() {
    ConfigurableListableBeanFactory factory = mock(ConfigurableListableBeanFactory.class);
    when(factory.containsBeanDefinition("entityManagerFactory")).thenReturn(false);
    BeanFactoryPostProcessor processor =
        FlywayMigrationConfig.entityManagerDependsOnFlyway();
    assertNotNull(processor);

    processor.postProcessBeanFactory(factory);

    verify(factory, never()).getBeanDefinition(anyString());
  }

  private static ConfigurableListableBeanFactory factoryWith(BeanDefinition definition) {
    ConfigurableListableBeanFactory factory = mock(ConfigurableListableBeanFactory.class);
    when(factory.containsBeanDefinition("entityManagerFactory")).thenReturn(true);
    when(factory.getBeanDefinition("entityManagerFactory")).thenReturn(definition);
    return factory;
  }
}
