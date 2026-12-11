package contrib.integration;

import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.repository.ContributionAuditEventRepository;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

// T035 [US2]: admin category governance over the real stack.
// Flow: church-admin creates an inactive custom-other category (201 with
// canonical "custom-other"), activates it (members then discover it),
// deactivates it (member submits stop with 422, past gifts stay intact),
// and every transition appends exactly one audit row with its own reason
// code. Cross-church admin writes and member writes get 403 with zero
// records and zero side effects. Red until T034 lands (no controller).
//
// Test-defined controller seam (T034 honors; mirrors CategoryContractTest
// canonical codes and ReportingIsolationTest principals):
//   POST   /admin/categories          {name,type,currency} -> 201
//   PUT    /admin/categories/{id}     {name,type,currency,active} -> 200
//   DELETE /admin/categories/{id}     -> 200 (deactivate)
//   GET    /categories?active=true    member discovery, church from principal
//   ?reason_code=... on admin writes becomes the audit reason code.
// Identity: TestingAuthenticationToken "admin-{church}" + ROLE_CHURCH_{church}
// is a church-admin; "member-{id}" + ROLE_MEMBER_{church} is a member.
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Testcontainers
class CategoryGovernanceTest {

  static final long CHURCH = 71L;
  static final long VICTIM = 72L;
  static final long ATTACKER = 73L;
  static final long MEMBER_CHURCH = 74L;
  static final long MEMBER = 901L;

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contributions_category_governance")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @Autowired
  MockMvc mvc;

  @Autowired
  ObjectMapper mapper;

  @Autowired
  ContributionCategoryRepository categories;

  @Autowired
  ContributionRepository contributions;

  @Autowired
  ContributionAuditEventRepository audits;

  @Test
  void lifecycleCreatesActivatesDiscoversDeactivatesWithExactAuditTrail() throws Exception {
    MvcResult created = mvc.perform(post("/admin/categories")
        .principal(adminCaller(CHURCH))
        .contentType(MediaType.APPLICATION_JSON)
        .queryParam("reason_code", "INITIAL_SETUP")
        .content("{\"name\":\"Harvest Giving\",\"type\":\"custom-other\",\"currency\":\"NGN\"}"))
        .andReturn();
    assertEquals(201, created.getResponse().getStatus());
    JsonNode body = mapper.readTree(created.getResponse().getContentAsString());
    assertEquals("custom-other", body.path("type").asText());
    assertEquals("NGN", body.path("currency").asText());
    assertFalse(body.path("active").asBoolean(true));
    long categoryId = body.path("id").asLong();
    assertTrue(categoryId > 0);
    assertAudit(CHURCH, 0, "CATEGORY_CREATED", "INITIAL_SETUP", categoryId);
    assertEquals(1, audits.findByChurchIdOrderByOccurredAtAsc(CHURCH).size());

    assertEquals(0, discover(CHURCH).size());

    MvcResult activated = mvc.perform(put("/admin/categories/{id}", categoryId)
        .principal(adminCaller(CHURCH))
        .contentType(MediaType.APPLICATION_JSON)
        .queryParam("reason_code", "SUNDAY_LAUNCH")
        .content("{\"name\":\"Harvest Giving\",\"type\":\"custom-other\","
            + "\"currency\":\"NGN\",\"active\":true}")).andReturn();
    assertEquals(200, activated.getResponse().getStatus());
    assertTrue(mapper.readTree(activated.getResponse().getContentAsString())
        .path("active").asBoolean());
    assertEquals(2, audits.findByChurchIdOrderByOccurredAtAsc(CHURCH).size());
    assertAudit(CHURCH, 1, "CATEGORY_ACTIVATED", "SUNDAY_LAUNCH", categoryId);

    JsonNode visible = discover(CHURCH);
    assertEquals(1, visible.size());
    assertEquals(categoryId, visible.get(0).path("id").asLong());
    assertEquals("custom-other", visible.get(0).path("type").asText());

    Contribution gift = contributions.save(new Contribution(CHURCH, categoryId, MEMBER,
        50_000L, Contribution.Currency.NGN, "gov-" + UUID.randomUUID(),
        "ref-" + UUID.randomUUID()));

    MvcResult deactivated = mvc.perform(delete("/admin/categories/{id}", categoryId)
        .principal(adminCaller(CHURCH))
        .queryParam("reason_code", "SEASON_CLOSED")).andReturn();
    assertEquals(200, deactivated.getResponse().getStatus());
    assertEquals(3, audits.findByChurchIdOrderByOccurredAtAsc(CHURCH).size());
    assertAudit(CHURCH, 2, "CATEGORY_DEACTIVATED", "SEASON_CLOSED", categoryId);
    assertEquals(0, discover(CHURCH).size());

    MvcResult stopped = mvc.perform(post("/contributions")
        .principal(memberCaller(CHURCH))
        .contentType(MediaType.APPLICATION_JSON)
        .header("Idempotency-Key", "gov-" + UUID.randomUUID())
        .content("{\"church_id\":" + CHURCH + ",\"category_id\":" + categoryId
            + ",\"member_id\":" + MEMBER
            + ",\"amountMinor\":500000,\"currency\":\"NGN\"}")).andReturn();
    assertEquals(422, stopped.getResponse().getStatus());

    List<Contribution> history = contributions.findByChurchIdAndCategoryId(CHURCH, categoryId);
    assertEquals(1, history.size());
    assertEquals(gift.getId(), history.get(0).getId());
    assertEquals(Contribution.Status.PENDING, history.get(0).getStatus());
    assertFalse(categories.findByChurchIdAndId(CHURCH, categoryId).orElseThrow().isActive());
  }

  @Test
  void crossChurchAdminWriteDeniedWith403AndZeroSideEffects() throws Exception {
    long victimId = categories.save(new ContributionCategory(VICTIM, "Victim Tithe",
        ContributionCategory.CategoryType.TITHE, ContributionCategory.Currency.NGN,
        true, null, null)).getId();
    int auditsBefore = audits.findByChurchIdOrderByOccurredAtAsc(VICTIM).size();

    MvcResult denied = mvc.perform(put("/admin/categories/{id}", victimId)
        .principal(adminCaller(ATTACKER))
        .contentType(MediaType.APPLICATION_JSON)
        .queryParam("reason_code", "HOSTILE_TAKEOVER")
        .content("{\"name\":\"Victim Tithe\",\"type\":\"tithe\","
            + "\"currency\":\"NGN\",\"active\":false}")).andReturn();
    assertEquals(403, denied.getResponse().getStatus());

    assertTrue(categories.findByChurchId(ATTACKER).isEmpty());
    assertTrue(audits.findByChurchIdOrderByOccurredAtAsc(ATTACKER).isEmpty());
    assertTrue(categories.findByChurchIdAndId(VICTIM, victimId).orElseThrow().isActive());
    assertEquals(auditsBefore, audits.findByChurchIdOrderByOccurredAtAsc(VICTIM).size());
  }

  @Test
  void memberWriteDeniedWith403AndZeroRecords() throws Exception {
    MvcResult denied = mvc.perform(post("/admin/categories")
        .principal(memberCaller(MEMBER_CHURCH))
        .contentType(MediaType.APPLICATION_JSON)
        .queryParam("reason_code", "MEMBER_REQUEST")
        .content("{\"name\":\"Sneaky Fund\",\"type\":\"custom-other\",\"currency\":\"NGN\"}"))
        .andReturn();
    assertEquals(403, denied.getResponse().getStatus());

    assertTrue(categories.findByChurchId(MEMBER_CHURCH).isEmpty());
    assertTrue(audits.findByChurchIdOrderByOccurredAtAsc(MEMBER_CHURCH).isEmpty());
  }

  JsonNode discover(long churchId) throws Exception {
    MvcResult result = mvc.perform(get("/contributions/categories")
        .principal(memberCaller(churchId))
        .queryParam("active", "true")).andReturn();
    assertEquals(200, result.getResponse().getStatus());
    return mapper.readTree(result.getResponse().getContentAsString());
  }

  void assertAudit(long churchId, int index, String action, String reason, long entityId) {
    var rows = audits.findByChurchIdOrderByOccurredAtAsc(churchId);
    assertEquals("admin-" + churchId, rows.get(index).getActorId());
    assertEquals(action, rows.get(index).getAction());
    assertEquals(reason, rows.get(index).getReasonCode());
    assertEquals(entityId, rows.get(index).getEntityId());
  }

  static TestingAuthenticationToken adminCaller(long churchId) {
    TestingAuthenticationToken token = new TestingAuthenticationToken(
        "admin-" + churchId, null, "ROLE_CHURCH_" + churchId, "ROLE_CHURCH_ADMIN");
    token.setAuthenticated(true);
    return token;
  }

  static TestingAuthenticationToken memberCaller(long churchId) {
    TestingAuthenticationToken token = new TestingAuthenticationToken(
        "member-" + MEMBER, null, "ROLE_MEMBER_" + churchId);
    token.setAuthenticated(true);
    return token;
  }
}
