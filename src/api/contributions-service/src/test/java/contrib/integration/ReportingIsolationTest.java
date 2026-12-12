package contrib.integration;

import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import java.util.Map;
import java.util.UUID;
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

// T041 [US4]: reporting stays church-scoped with exact filter sets.
// Seeds two churches with settled, pending, and reversed gifts, then
// checks category, status, and date filters return exact scoped sets,
// totals equal per-currency settled sums with zero conversion, and a
// cross-church read gets 403 SCOPE_DENIED with zero side effects.
// Red until T040 lands (no ReportingController yet).
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Testcontainers
class ReportingIsolationTest {

  static final long CHURCH_A = 41L;
  static final long CHURCH_B = 42L;
  static final long CHURCH_C = 43L;
  static final long CHURCH_D = 44L;

  static final long NGN_SETTLED = 5_000L;
  static final long USD_SETTLED = 200L;
  static final long NGN_PENDING = 7_000L;
  static final long NGN_REVERSED = 9_000L;
  static final long OTHER_CHURCH_SETTLED = 60_000L;

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contributions_reporting_isolation")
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

  @Test
  void reportsStayScopedWithExactFiltersAndPerCurrencySettledTotals() throws Exception {
    long titheA = category(CHURCH_A, "Tithe", ContributionCategory.CategoryType.TITHE,
        ContributionCategory.Currency.NGN);
    long offeringA = category(CHURCH_A, "Offering", ContributionCategory.CategoryType.OFFERING,
        ContributionCategory.Currency.USD);
    long titheB = category(CHURCH_B, "Tithe", ContributionCategory.CategoryType.TITHE,
        ContributionCategory.Currency.NGN);

    Contribution settledNgn = gifts(CHURCH_A, titheA, 701L, NGN_SETTLED,
        Contribution.Currency.NGN, Contribution.Status.SETTLED);
    Contribution settledUsd = gifts(CHURCH_A, offeringA, 702L, USD_SETTLED,
        Contribution.Currency.USD, Contribution.Status.SETTLED);
    Contribution pending = gifts(CHURCH_A, titheA, 703L, NGN_PENDING,
        Contribution.Currency.NGN, Contribution.Status.PENDING);
    Contribution reversed = gifts(CHURCH_A, titheA, 704L, NGN_REVERSED,
        Contribution.Currency.NGN, Contribution.Status.REVERSED);
    Contribution otherChurch = gifts(CHURCH_B, titheB, 705L, OTHER_CHURCH_SETTLED,
        Contribution.Currency.NGN, Contribution.Status.SETTLED);

    JsonNode byCategory = readRecords(CHURCH_A,
        "category_id", String.valueOf(titheA), "status", null, "from", null, "to", null);
    assertEquals(3, byCategory.size());
    assertContainsExactly(byCategory, settledNgn.getId(), pending.getId(), reversed.getId());

    JsonNode settledOnly = readRecords(CHURCH_A,
        "category_id", null, "status", "settled", "from", null, "to", null);
    assertEquals(2, settledOnly.size());
    assertContainsExactly(settledOnly, settledNgn.getId(), settledUsd.getId());

    JsonNode emptyWindow = readRecords(CHURCH_A,
        "category_id", null, "status", null, "from", "2030-01-01T00:00:00Z", "to", null);
    assertEquals(0, emptyWindow.size());

    JsonNode fullWindow = readRecords(CHURCH_A,
        "category_id", null, "status", null, "from", "2020-01-01T00:00:00Z",
        "to", "2030-01-01T00:00:00Z");
    assertEquals(4, fullWindow.size());

    for (JsonNode row : fullWindow) {
      assertEquals(String.valueOf(CHURCH_A), row.path("churchId").asText());
    }

    MvcResult totals = mvc.perform(get("/admin/contributions/totals")
        .principal(adminCaller(CHURCH_A))).andReturn();
    assertEquals(200, totals.getResponse().getStatus());
    JsonNode body = mapper.readTree(totals.getResponse().getContentAsString());
    assertEquals(NGN_SETTLED, body.path("NGN").asLong());
    assertEquals(USD_SETTLED, body.path("USD").asLong());
    assertEquals(2, body.size());
    assertTrue(otherChurch.getId() != null);
  }

  @Test
  void crossChurchReadIsDeniedWithZeroSideEffects() throws Exception {
    long titheC = category(CHURCH_C, "Tithe", ContributionCategory.CategoryType.TITHE,
        ContributionCategory.Currency.NGN);
    category(CHURCH_D, "Tithe", ContributionCategory.CategoryType.TITHE,
        ContributionCategory.Currency.NGN);
    Contribution owned = gifts(CHURCH_C, titheC, 801L, 3_000L,
        Contribution.Currency.NGN, Contribution.Status.SETTLED);

    int churchCBefore = contributions.findByChurchId(CHURCH_C).size();
    int churchDBefore = contributions.findByChurchId(CHURCH_D).size();

    MvcResult denied = mvc.perform(get("/contributions/{id}", owned.getId())
        .principal(adminCaller(CHURCH_D))).andReturn();
    assertEquals(403, denied.getResponse().getStatus());
    JsonNode denial = mapper.readTree(denied.getResponse().getContentAsString());
    assertEquals("SCOPE_DENIED", denial.path("code").asText());

    JsonNode foreignRecords = readRecords(CHURCH_D,
        "category_id", null, "status", null, "from", null, "to", null);
    for (JsonNode row : foreignRecords) {
      assertTrue(row.path("id").asLong() != owned.getId(),
          "church D records must not include church C gift " + owned.getId());
    }

    assertEquals(churchCBefore, contributions.findByChurchId(CHURCH_C).size());
    assertEquals(churchDBefore, contributions.findByChurchId(CHURCH_D).size());
  }

  // Quickstart step 5: a Church B admin that also presents Church A scope
  // must be denied, not silently narrowed to one church. The list endpoint
  // takes no scope from the request, so the cross-church claim arrives on the
  // verified principal; two churches is ambiguous and must fail closed with
  // SCOPE_DENIED, zero disclosed records, and zero state change.
  @Test
  void crossChurchAdminListDeniedWithScopeCodeAndZeroSideEffects() throws Exception {
    long titheA = category(CHURCH_A, "Tithe", ContributionCategory.CategoryType.TITHE,
        ContributionCategory.Currency.NGN);
    Contribution churchAGift = gifts(CHURCH_A, titheA, 901L, 12_000L,
        Contribution.Currency.NGN, Contribution.Status.SETTLED);

    int churchABefore = contributions.findByChurchId(CHURCH_A).size();
    int churchBBefore = contributions.findByChurchId(CHURCH_B).size();

    TestingAuthenticationToken churchBAdmin = adminCaller(CHURCH_B);
    churchBAdmin.setDetails(Map.of("churchId", String.valueOf(CHURCH_A)));

    MvcResult denied = mvc.perform(get("/admin/contributions")
        .principal(churchBAdmin)
        .header("X-Correlation-Id", "corr-cross-church-1")
        .param("church_id", String.valueOf(CHURCH_A))).andReturn();

    assertEquals(403, denied.getResponse().getStatus());
    String body = denied.getResponse().getContentAsString();
    JsonNode denial = mapper.readTree(body);
    assertEquals("SCOPE_DENIED", denial.path("code").asText());
    assertFalse(denial.path("correlationId").asText().isBlank());
    assertEquals("corr-cross-church-1", denial.path("correlationId").asText());
    assertFalse(body.contains("\"id\":" + churchAGift.getId()));
    assertFalse(body.contains("\"churchId\":" + CHURCH_A));

    assertEquals(churchABefore, contributions.findByChurchId(CHURCH_A).size());
    assertEquals(churchBBefore, contributions.findByChurchId(CHURCH_B).size());
  }

  long category(long churchId, String name, ContributionCategory.CategoryType type,
      ContributionCategory.Currency currency) {
    return categories.save(
        new ContributionCategory(churchId, name + "-" + UUID.randomUUID(), type,
            currency, true, null, null)).getId();
  }

  Contribution gifts(long churchId, long categoryId, long memberId, long amountMinor,
      Contribution.Currency currency, Contribution.Status target) {
    Contribution gift = new Contribution(churchId, categoryId, memberId, amountMinor,
        currency, "iso-" + UUID.randomUUID(), "ref-" + UUID.randomUUID());
    if (target == Contribution.Status.SETTLED) {
      gift.transitionTo(Contribution.Status.SETTLED);
    }
    if (target == Contribution.Status.REVERSED) {
      gift.transitionTo(Contribution.Status.SETTLED);
      gift.transitionTo(Contribution.Status.REVERSED);
    }
    return contributions.save(gift);
  }

  JsonNode readRecords(long churchId, String... filters) throws Exception {
    var request = get("/admin/contributions").principal(adminCaller(churchId));
    for (int i = 0; i + 1 < filters.length; i += 2) {
      if (filters[i + 1] != null) {
        request.param(filters[i], filters[i + 1]);
      }
    }
    MvcResult result = mvc.perform(request).andReturn();
    assertEquals(200, result.getResponse().getStatus());
    return mapper.readTree(result.getResponse().getContentAsString());
  }

  void assertContainsExactly(JsonNode rows, long... ids) {
    assertEquals(ids.length, rows.size());
    for (long id : ids) {
      boolean found = false;
      for (JsonNode row : rows) {
        if (row.path("id").asLong() == id) {
          found = true;
          break;
        }
      }
      assertTrue(found, "expected record " + id + " in " + rows);
    }
  }

  static TestingAuthenticationToken adminCaller(long churchId) {
    TestingAuthenticationToken token = new TestingAuthenticationToken(
        "admin-" + churchId, null, "ROLE_CHURCH_" + churchId, "ROLE_CHURCH_ADMIN");
    token.setAuthenticated(true);
    return token;
  }
}
