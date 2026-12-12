package contrib.integration;

import contrib.domain.ContributionAuditEvent;
import contrib.domain.ContributionAuditEvent.EntityType;
import contrib.repository.ContributionAuditEventRepository;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

// T059 [US3]: the audit trail read surface stays church-scoped.
// Seeds two churches, checks newest-first order, exact field set, every
// filter, a conflicting principal (403 SCOPE_DENIED, zero records), a
// non-numeric scope, coded 400s, 401, and the gateway path.
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Testcontainers
class AuditTrailIsolationTest {

  static final String PATH = "/admin/audit-events";
  static final String GATEWAY_PATH = "/api/v1/admin/audit-events";
  static final long CHURCH_A = 51L;
  static final long CHURCH_B = 52L;
  static final long CHURCH_C = 53L;
  static final long CHURCH_D = 54L;
  static final long CHURCH_E = 55L;
  static final Instant T1 = Instant.parse("2026-12-01T10:00:00Z");
  static final Instant T2 = Instant.parse("2026-12-02T10:00:00Z");
  static final Instant T3 = Instant.parse("2026-12-03T10:00:00Z");

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contributions_audit_isolation")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @Autowired
  MockMvc mvc;

  @Autowired
  ObjectMapper mapper;

  @Autowired
  ContributionAuditEventRepository audits;

  @Test
  void trailStaysScopedNewestFirstWithExactFilters() throws Exception {
    long catCreated = audit(CHURCH_A, "CATEGORY_CREATED", EntityType.CATEGORY, 11L, T1);
    long giftSettled = audit(CHURCH_A, "CONTRIBUTION_SETTLED", EntityType.CONTRIBUTION, 12L, T2);
    long catUpdated = audit(CHURCH_A, "CATEGORY_UPDATED", EntityType.CATEGORY, 11L, T3);
    long otherChurch = audit(CHURCH_B, "CATEGORY_CREATED", EntityType.CATEGORY, 21L, T2);

    JsonNode all = read(CHURCH_A);
    assertEquals(3, all.size());
    assertEquals(catUpdated, all.get(0).path("id").asLong());
    assertEquals(giftSettled, all.get(1).path("id").asLong());
    assertEquals(catCreated, all.get(2).path("id").asLong());
    assertEquals(7, all.get(0).size());
    assertEquals("CATEGORY", all.get(0).path("entityType").asText());
    assertEquals("admin-51", all.get(0).path("actorId").asText());
    assertEquals("ADMIN_REQUEST", all.get(0).path("reasonCode").asText());
    assertFalse(all.toString().contains("\"churchId\""));

    assertEquals(2, read(CHURCH_A, "entity_type", "CATEGORY").size());
    assertEquals(1, read(CHURCH_A, "action", "CONTRIBUTION_SETTLED").size());
    assertEquals(2, read(CHURCH_A, "from", T2.toString()).size());
    assertEquals(2, read(CHURCH_A, "to", T2.toString()).size());
    assertEquals(1, read(CHURCH_A, "from", T2.toString(), "to", T2.toString()).size());
    assertEquals(0, read(CHURCH_A, "from", T3.toString(), "to", T1.toString()).size());

    JsonNode churchB = read(CHURCH_B);
    assertEquals(1, churchB.size());
    assertEquals(otherChurch, churchB.get(0).path("id").asLong());
    for (JsonNode row : all) {
      assertTrue(row.path("id").asLong() != otherChurch);
    }
  }

  @Test
  void conflictingChurchScopeDeniedWithZeroRecords() throws Exception {
    long owned = audit(CHURCH_C, "CATEGORY_CREATED", EntityType.CATEGORY, 31L, T1);
    int before = audits.findByChurchIdOrderByOccurredAtAsc(CHURCH_C).size();

    TestingAuthenticationToken conflict = new TestingAuthenticationToken(
        "admin-53", null, "ROLE_CHURCH_" + CHURCH_C, "ROLE_CHURCH_" + CHURCH_D);
    conflict.setAuthenticated(true);
    MvcResult denied = mvc.perform(get(PATH).principal(conflict)).andReturn();

    JsonNode body = error(denied, 403);
    assertEquals("SCOPE_DENIED", body.path("code").asText());
    assertFalse(body.toString().contains("\"id\":" + owned));
    assertEquals(before, audits.findByChurchIdOrderByOccurredAtAsc(CHURCH_C).size());
  }

  @Test
  void nonNumericChurchScopeDeniedWithScopeCode() throws Exception {
    TestingAuthenticationToken odd = new TestingAuthenticationToken("admin-odd", null);
    odd.setAuthenticated(true);
    odd.setDetails(Map.of("churchId", "church-a"));

    JsonNode body = error(mvc.perform(get(PATH).principal(odd)).andReturn(), 403);

    assertEquals("SCOPE_DENIED", body.path("code").asText());
  }

  @Test
  void invalidFiltersReturn400WithCode() throws Exception {
    audit(CHURCH_D, "CATEGORY_CREATED", EntityType.CATEGORY, 41L, T1);

    assertEquals("VALIDATION_FAILED",
        error(perform(CHURCH_D, PATH, "entity_type", "MEMBER"), 400).path("code").asText());
    assertEquals("VALIDATION_FAILED",
        error(perform(CHURCH_D, PATH, "from", "not-a-date"), 400).path("code").asText());
    assertEquals("VALIDATION_FAILED",
        error(perform(CHURCH_D, PATH, "to", "2026-13-01"), 400).path("code").asText());
  }

  @Test
  void missingIdentityReturns401() throws Exception {
    JsonNode body = error(mvc.perform(get(PATH)).andReturn(), 401);

    assertEquals("NO_IDENTITY", body.path("code").asText());
  }

  @Test
  void gatewayPathServesTheSameScopedTrail() throws Exception {
    long owned = audit(CHURCH_E, "CATEGORY_CREATED", EntityType.CATEGORY, 51L, T1);

    MvcResult result = perform(CHURCH_E, GATEWAY_PATH);
    assertEquals(200, result.getResponse().getStatus());
    JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
    assertEquals(1, body.size());
    assertEquals(owned, body.get(0).path("id").asLong());
  }

  long audit(long churchId, String action, EntityType type, long entityId,
      Instant occurredAt) {
    return audits.save(new ContributionAuditEvent(churchId, "admin-" + churchId, action,
        type, entityId, "ADMIN_REQUEST", occurredAt)).getId();
  }

  MvcResult perform(long churchId, String path, String... filters) throws Exception {
    var request = get(path).principal(adminCaller(churchId));
    for (int i = 0; i + 1 < filters.length; i += 2) {
      if (filters[i + 1] != null) {
        request.param(filters[i], filters[i + 1]);
      }
    }
    return mvc.perform(request).andReturn();
  }

  JsonNode read(long churchId, String... filters) throws Exception {
    MvcResult result = perform(churchId, PATH, filters);
    assertEquals(200, result.getResponse().getStatus());
    return mapper.readTree(result.getResponse().getContentAsString());
  }

  JsonNode error(MvcResult result, int status) throws Exception {
    assertEquals(status, result.getResponse().getStatus());
    return mapper.readTree(result.getResponse().getContentAsString());
  }

  static TestingAuthenticationToken adminCaller(long churchId) {
    TestingAuthenticationToken token = new TestingAuthenticationToken(
        "admin-" + churchId, null, "ROLE_CHURCH_" + churchId, "ROLE_CHURCH_ADMIN");
    token.setAuthenticated(true);
    return token;
  }
}
