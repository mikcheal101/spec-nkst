package contrib.integration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

/**
 * T044 [US2] access matrix for the member contributions surface
 * (FR-018, FR-019, FR-029, SC-005): Guest 403, onboarding-incomplete 403,
 * cross-member denial, and cross-tenant denial, each with zero state change.
 *
 * <p>Eligibility seam for the guard in T054: the verified principal carries
 * member claims as Authentication details. {@code tier} is GUEST,
 * STANDARD_MEMBER, or VERIFIED_COMMUNICANT and {@code onboarding_required}
 * mirrors the auth token claim. A Guest also carries ROLE_GUEST. A caller
 * without a denying claim stays eligible, so existing suites keep meaning.
 *
 * <p>Red-first: Guest and onboarding requests are served today, and
 * same-church reads return another member's record.
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MemberContributionAccessTest {

  static final long CHURCH = 17L;
  static final long OTHER_CHURCH = 18L;
  static final long OWNER = 901L;
  static final long PEER = 902L;
  static final long FOREIGN = 903L;
  static final long GUEST = 55L;
  static final long ONBOARDING = 56L;

  static final AtomicLong GATEWAY_CALLS = new AtomicLong();

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contributions_member_access")
      .withUsername("root")
      .withPassword("test");

  @Container
  @ServiceConnection
  static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka-native:3.8.0");

  static HttpServer paystackStub;

  @DynamicPropertySource
  static void gatewayProps(DynamicPropertyRegistry registry) throws Exception {
    paystackStub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    paystackStub.createContext("/transaction/initialize", exchange -> {
      GATEWAY_CALLS.incrementAndGet();
      respond(exchange, "{\"status\":true,\"data\":{\"authorization_url\":"
          + "\"https://checkout.paystack.test/pay/stub\",\"reference\":\"stub-ref\"}}");
    });
    paystackStub.createContext("/dedicated_account/assign", exchange ->
        respond(exchange, "{\"status\":true,\"data\":{\"account_number\":\"0123456789\","
            + "\"bank\":{\"name\":\"Wema Bank\"}}}"));
    paystackStub.start();
    String base = "http://127.0.0.1:" + paystackStub.getAddress().getPort();
    registry.add("paystack.base-url", () -> base);
    registry.add("paystack.secret-key", () -> "sk_test_only");
    registry.add("paystack.dedicated-account.preferred-bank", () -> "test-bank");
    registry.add("paystack.dedicated-account.customer-email", () -> "member@example.test");
    registry.add("paystack.dedicated-account.customer-first-name", () -> "Member");
    registry.add("paystack.dedicated-account.customer-last-name", () -> "Test");
    registry.add("paystack.dedicated-account.customer-phone", () -> "+2348000000000");
  }

  @AfterAll
  static void stopStub() {
    if (paystackStub != null) {
      paystackStub.stop(0);
    }
  }

  @Autowired
  private MockMvc mvc;

  @Autowired
  private ContributionCategoryRepository categories;

  @Autowired
  private ContributionRepository contributions;

  private long churchCategory;
  private long otherChurchCategory;
  private long ownerContribution;

  @BeforeAll
  void seed() {
    churchCategory = categories.save(new ContributionCategory(CHURCH, "Tithe",
        ContributionCategory.CategoryType.TITHE, ContributionCategory.Currency.NGN,
        true, null, null)).getId();
    otherChurchCategory = categories.save(new ContributionCategory(OTHER_CHURCH, "Offering",
        ContributionCategory.CategoryType.OFFERING, ContributionCategory.Currency.NGN,
        true, null, null)).getId();
    ownerContribution = contributions.save(new Contribution(CHURCH, churchCategory, OWNER,
        5_000L, Contribution.Currency.NGN, "owner-key-1", "owner-ref-1")).getId();
  }

  @Test
  void guest_cannotListCategoriesOrHistory() throws Exception {
    assertEquals(403, call(get("/contributions/categories"), guest()).getResponse().getStatus());
    assertEquals(403, call(get("/contributions"), guest()).getResponse().getStatus());
  }

  @Test
  void guest_cannotSubmitAndCreatesNoRow() throws Exception {
    int rows = contributions.findByChurchId(CHURCH).size();
    long calls = GATEWAY_CALLS.get();
    MvcResult result = call(giving(churchCategory, "guest-key-" + UUID.randomUUID()), guest());
    assertAll(() -> assertEquals(403, result.getResponse().getStatus()),
        () -> assertEquals(rows, contributions.findByChurchId(CHURCH).size()),
        () -> assertEquals(calls, GATEWAY_CALLS.get(), "denied Guest never reaches gateway"));
  }

  @Test
  void guest_cannotReadContribution() throws Exception {
    assertEquals(403,
        call(get("/contributions/{id}", ownerContribution), guest()).getResponse().getStatus());
  }

  @Test
  void guest_cannotReadReceipt() throws Exception {
    assertEquals(403,
        call(get("/contributions/{id}/receipt", ownerContribution), guest())
            .getResponse().getStatus());
  }

  @Test
  void guest_cannotInitiateDva() throws Exception {
    int rows = contributions.findByChurchId(CHURCH).size();

    MvcResult result = call(post("/contributions/bank-transfer/initiate")
        .header("Idempotency-Key", "guest-dva-" + UUID.randomUUID())
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"category_id\":" + churchCategory + ",\"amountMinor\":5000,"
            + "\"currency\":\"NGN\"}"), guest());

    assertEquals(403, result.getResponse().getStatus());
    assertEquals(rows, contributions.findByChurchId(CHURCH).size());
  }

  @Test
  void onboardingIncomplete_cannotListCategories() throws Exception {
    assertEquals(403, call(get("/contributions/categories"), onboarding())
        .getResponse().getStatus());
  }

  @Test
  void onboardingIncomplete_cannotSubmitAndCreatesNoRow() throws Exception {
    int rows = contributions.findByChurchId(CHURCH).size();
    long calls = GATEWAY_CALLS.get();

    MvcResult result = call(giving(churchCategory, "onboarding-key-" + UUID.randomUUID()),
        onboarding());
    assertAll(() -> assertEquals(403, result.getResponse().getStatus()),
        () -> assertEquals(rows, contributions.findByChurchId(CHURCH).size()),
        () -> assertEquals(calls, GATEWAY_CALLS.get(), "gated member never reaches gateway"));
  }

  @Test
  void standardMember_canListCategoriesAndSubmit() throws Exception {
    int rows = contributions.findByChurchId(CHURCH).size();

    assertEquals(200, call(get("/contributions/categories"), member(904L, CHURCH))
        .getResponse().getStatus());
    assertEquals(201, call(giving(churchCategory, "member-key-" + UUID.randomUUID()),
        member(904L, CHURCH)).getResponse().getStatus());
    assertEquals(rows + 1, contributions.findByChurchId(CHURCH).size());
  }

  @Test
  void crossMemberRead_deniedWithoutDisclosure() throws Exception {
    Contribution before = contributions.findByChurchIdAndId(CHURCH, ownerContribution)
        .orElseThrow();
    MvcResult result = call(get("/contributions/{id}", ownerContribution),
        member(PEER, CHURCH));

    assertEquals(403, result.getResponse().getStatus());
    String body = result.getResponse().getContentAsString();
    assertFalse(body.contains("5000"), "denial leaks the amount");
    assertFalse(body.contains("owner-ref-1"), "denial leaks the reference");
    Contribution after = contributions.findByChurchIdAndId(CHURCH, ownerContribution)
        .orElseThrow();
    assertEquals(before.getStatus(), after.getStatus());
    assertEquals(before.getVersion(), after.getVersion());
  }

  @Test
  void crossTenantRead_deniedWithoutDisclosure() throws Exception {
    MvcResult result = call(get("/contributions/{id}", ownerContribution),
        member(FOREIGN, OTHER_CHURCH));
    assertEquals(403, result.getResponse().getStatus());
    String body = result.getResponse().getContentAsString();
    assertFalse(body.contains("5000"), "denial leaks the amount");
    assertFalse(body.contains("owner-ref-1"), "denial leaks the reference");
  }

  @Test
  void crossTenantSubmit_foreignCategory_deniedWithZeroStateChange() throws Exception {
    int rows = contributions.findByChurchId(OTHER_CHURCH).size();

    MvcResult result = call(giving(churchCategory, "foreign-key-" + UUID.randomUUID()),
        member(FOREIGN, OTHER_CHURCH));

    assertEquals(403, result.getResponse().getStatus());
    assertEquals(rows, contributions.findByChurchId(OTHER_CHURCH).size());
  }

  private MvcResult call(MockHttpServletRequestBuilder request, Authentication caller)
      throws Exception {
    return mvc.perform(request.principal(caller)).andReturn();
  }

  private static MockHttpServletRequestBuilder giving(long categoryId, String key) {
    return post("/contributions")
        .header("Idempotency-Key", key)
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"category_id\":" + categoryId + ",\"amountMinor\":5000,"
            + "\"currency\":\"NGN\"}");
  }

  private static TestingAuthenticationToken member(long memberId, long churchId) {
    TestingAuthenticationToken token = new TestingAuthenticationToken(
        "member-" + memberId, null, "ROLE_MEMBER_" + churchId);
    token.setAuthenticated(true);
    token.setDetails(new HashMap<>(Map.of("tier", "STANDARD_MEMBER")));
    return token;
  }

  private static TestingAuthenticationToken guest() {
    TestingAuthenticationToken token = new TestingAuthenticationToken(
        "member-" + GUEST, null, "ROLE_GUEST", "ROLE_MEMBER_" + CHURCH);
    token.setAuthenticated(true);
    token.setDetails(new HashMap<>(Map.of("tier", "GUEST")));
    return token;
  }

  private static TestingAuthenticationToken onboarding() {
    TestingAuthenticationToken token = member(ONBOARDING, CHURCH);
    token.setDetails(new HashMap<>(Map.of("tier", "STANDARD_MEMBER",
        "onboarding_required", true)));
    return token;
  }

  static void respond(HttpExchange exchange, String json) {
    try {
      exchange.getRequestBody().readAllBytes();
      byte[] out = json.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().set("Content-Type", "application/json");
      exchange.sendResponseHeaders(200, out.length);
      try (OutputStream body = exchange.getResponseBody()) {
        body.write(out);
      }
    } catch (Exception ex) {
      throw new IllegalStateException("stub reply failed", ex);
    }
  }
}
