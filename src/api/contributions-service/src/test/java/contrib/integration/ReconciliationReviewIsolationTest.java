package contrib.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.domain.PaymentReconciliation;
import contrib.domain.PaymentReconciliation.MatchResult;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import contrib.repository.PaymentReconciliationRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

// T060 [FR-012]: the admin reconciliation review queue stays church-scoped.
// Seeds two churches with MATCHED, MISMATCHED, and UNMATCHED rows, then
// checks exact filters, newest-first order, the response field set, and a
// conflicting principal that gets 403 SCOPE_DENIED with zero records.
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Testcontainers
class ReconciliationReviewIsolationTest {

  static final String PATH = "/admin/reconciliations";
  static final long CHURCH_A = 61L;
  static final long CHURCH_B = 62L;
  static final long CHURCH_C = 63L;
  static final long CHURCH_D = 64L;
  static final Instant T1 = Instant.parse("2026-12-01T10:00:00Z");
  static final Instant T2 = T1.plusSeconds(3600);
  static final Instant T3 = T2.plusSeconds(3600);
  static final Instant T4 = T3.plusSeconds(3600);
  static final Set<String> REVIEW_FIELDS = Set.of("id", "contributionId",
      "gatewayReference", "gatewayEventId", "matchResult", "createdAt", "updatedAt");

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contributions_reconciliation_isolation")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @Autowired
  MockMvc mvc;

  @Autowired
  ObjectMapper mapper;

  @Autowired
  PaymentReconciliationRepository reconciliations;

  @Autowired
  ContributionRepository contributions;

  @Autowired
  ContributionCategoryRepository categories;

  @Test
  void queueIsChurchScopedSortedAndFiltered() throws Exception {
    PaymentReconciliation mismatch = save(CHURCH_A, 501L, MatchResult.MISMATCHED, T1);
    PaymentReconciliation unmatched = save(CHURCH_A, null, MatchResult.UNMATCHED, T2);
    PaymentReconciliation matched = save(CHURCH_A, 503L, MatchResult.MATCHED, T3);
    PaymentReconciliation foreign = save(CHURCH_B, 601L, MatchResult.MISMATCHED, T4);

    JsonNode all = read(CHURCH_A);
    assertEquals(3, all.size());
    assertEquals(List.of(matched.getId(), unmatched.getId(), mismatch.getId()), ids(all));
    for (JsonNode row : all) {
      assertEquals(REVIEW_FIELDS, fieldNames(row));
    }
    assertFalse(ids(all).contains(foreign.getId()));
    assertEquals(List.of(foreign.getId()), ids(read(CHURCH_B)));

    assertEquals(List.of(mismatch.getId()), ids(read(CHURCH_A, "match_result", "MISMATCHED")));
    assertEquals(List.of(unmatched.getId()), ids(read(CHURCH_A, "match_result", "UNMATCHED")));
    assertEquals(List.of(matched.getId()), ids(read(CHURCH_A, "match_result", "MATCHED")));

    assertEquals(List.of(matched.getId(), unmatched.getId()),
        ids(read(CHURCH_A, "from", T2.toString())));
    assertEquals(List.of(unmatched.getId(), mismatch.getId()),
        ids(read(CHURCH_A, "to", T2.toString())));
    assertEquals(List.of(unmatched.getId()),
        ids(read(CHURCH_A, "from", T2.toString(), "to", T2.toString())));
    assertEquals(List.of(unmatched.getId()), ids(read(CHURCH_A, "match_result", "UNMATCHED",
        "from", T2.toString(), "to", T2.toString())));
    assertEquals(List.of(), ids(read(CHURCH_A, "from", T4.toString())));

    JsonNode newest = all.get(0);
    assertEquals(matched.getId(), newest.path("id").asLong());
    assertEquals(matched.getContributionId(), newest.path("contributionId").asLong());
    assertTrue(newest.path("gatewayReference").asText().startsWith("ref-"));
    assertTrue(newest.path("gatewayEventId").asText().startsWith("evt-"));
    assertEquals("MATCHED", newest.path("matchResult").asText());
    assertEquals(T3.toString(), newest.path("createdAt").asText());
    assertEquals(T3.plusSeconds(5).toString(), newest.path("updatedAt").asText());
    assertTrue(newest.path("churchId").isMissingNode());
  }

  @Test
  void conflictingChurchScopeIsDeniedWithZeroRecords() throws Exception {
    PaymentReconciliation ownedC = save(CHURCH_C, 701L, MatchResult.MISMATCHED, T1);
    PaymentReconciliation ownedD = save(CHURCH_D, 702L, MatchResult.UNMATCHED, T2);
    int cBefore = reconciliations.findForReview(CHURCH_C, null, null, null).size();
    int dBefore = reconciliations.findForReview(CHURCH_D, null, null, null).size();

    TestingAuthenticationToken conflicting = adminCaller(CHURCH_C);
    conflicting.setDetails(Map.of("churchId", String.valueOf(CHURCH_D)));

    MvcResult denied = mvc.perform(get(PATH).principal(conflicting)).andReturn();
    assertEquals(403, denied.getResponse().getStatus());
    String body = denied.getResponse().getContentAsString();
    JsonNode denial = mapper.readTree(body);
    assertEquals("SCOPE_DENIED", denial.path("code").asText());
    assertFalse(body.contains("\"id\":" + ownedC.getId()));
    assertFalse(body.contains("\"id\":" + ownedD.getId()));

    assertEquals(cBefore, reconciliations.findForReview(CHURCH_C, null, null, null).size());
    assertEquals(dBefore, reconciliations.findForReview(CHURCH_D, null, null, null).size());
    assertEquals(List.of(ownedC.getId()), ids(read(CHURCH_C)));
    assertEquals(List.of(ownedD.getId()), ids(read(CHURCH_D)));
  }

  PaymentReconciliation save(long churchId, Long contributionId, MatchResult result,
      Instant received) {
    Long linked = contributionId == null ? null : link(churchId);
    return reconciliations.save(new PaymentReconciliation(churchId, linked,
        "ref-" + UUID.randomUUID(), "evt-" + UUID.randomUUID(), result, null,
        received, received.plusSeconds(5)));
  }

  // Links one real contribution so the V2 RESTRICT foreign key holds.
  // The passed-in id is a placeholder; the stored row carries the real id.
  private Long link(long churchId) {
    ContributionCategory category = categories.save(new ContributionCategory(churchId,
        "Review", ContributionCategory.CategoryType.OFFERING,
        ContributionCategory.Currency.NGN, true, null, null));
    Contribution gift = contributions.save(new Contribution(churchId, category.getId(),
        9000L, 1000L, Contribution.Currency.NGN, "recon-" + UUID.randomUUID(),
        "ref-link-" + UUID.randomUUID()));
    return gift.getId();
  }

  JsonNode read(long churchId, String... filters) throws Exception {
    var request = get(PATH).principal(adminCaller(churchId));
    for (int i = 0; i + 1 < filters.length; i += 2) {
      request.param(filters[i], filters[i + 1]);
    }
    MvcResult result = mvc.perform(request).andReturn();
    assertEquals(200, result.getResponse().getStatus());
    return mapper.readTree(result.getResponse().getContentAsString());
  }

  static List<Long> ids(JsonNode rows) {
    List<Long> ids = new ArrayList<>();
    for (JsonNode row : rows) {
      ids.add(row.path("id").asLong());
    }
    return ids;
  }

  static Set<String> fieldNames(JsonNode row) {
    return new HashSet<>(row.propertyNames());
  }

  static TestingAuthenticationToken adminCaller(long churchId) {
    TestingAuthenticationToken token = new TestingAuthenticationToken(
        "admin-" + churchId, null, "ROLE_CHURCH_" + churchId, "ROLE_CHURCH_ADMIN");
    token.setAuthenticated(true);
    return token;
  }
}
