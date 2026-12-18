package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ledger.config.LiquibaseMigrationConfig;
import ledger.domain.RedactionService;
import ledger.service.RedactionEgressHook;
import org.junit.jupiter.api.Test;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.liquibase.autoconfigure.LiquibaseConnectionDetails;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

// Branch coverage for null guards and Liquibase identity wiring (021-audit-log-ledger).
// No Spring context, no Docker: the identity bean only resolves coordinates.
class EgressHookLiquibaseBranchesTest {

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
  void liquibaseConnectionDetailsBuildsMigrationIdentity() {
    JdbcConnectionDetails runtime = mock(JdbcConnectionDetails.class);
    when(runtime.getJdbcUrl()).thenReturn(
        "jdbc:mysql://localhost:3311/church_audit_ledger_db");
    when(runtime.getUsername()).thenReturn("audit_app");
    when(runtime.getPassword()).thenReturn("runtime-only");
    MockEnvironment env = new MockEnvironment();
    env.setProperty("spring.liquibase.user", "audit_migrator");
    env.setProperty("spring.liquibase.password", "test-only-password");

    LiquibaseConnectionDetails details =
        new LiquibaseMigrationConfig().liquibaseConnectionDetails(env, runtime);

    assertNotNull(details);
    assertEquals("audit_migrator", details.getUsername());
    assertEquals("test-only-password", details.getPassword());
    assertEquals("jdbc:mysql://localhost:3311/church_audit_ledger_db",
        details.getJdbcUrl());
  }
}
