package contrib.contract;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * T043 [US2] member contributions contract test against
 * contracts/contributions-api.openapi.yaml: categories, submit, history,
 * receipt, dedicated virtual account, and the absence of a manual proof
 * upload endpoint (FR-023).
 *
 * <p>Requests keep the current snake-case input shape and replies are checked
 * for the OpenAPI required fields. Red-first: history and receipt are not
 * mapped, the submit reply lacks channel and createdAt, the DVA reply lacks
 * accountName, and the proof-upload guard must stay green.
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MemberContributionContractTest {

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contributions_member_contract")
      .withUsername("root")
      .withPassword("test");

  @Container
  @ServiceConnection
  static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka-native:3.8.0");

  private static final Set<String> STATUSES = Set.of("pending", "settled", "reversed", "failed");
  private static final String MEMBER_TOKEN = "Bearer test-member-token";

  static HttpServer paystackStub;

  @DynamicPropertySource
  static void gatewayProps(DynamicPropertyRegistry registry) throws Exception {
    paystackStub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    paystackStub.createContext("/transaction/initialize", MemberContributionContractTest::initialize);
    paystackStub.createContext("/dedicated_account/assign", MemberContributionContractTest::assign);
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
  private ObjectMapper mapper;

  @Autowired
  private ContributionCategoryRepository categories;

  @Autowired
  private ContributionRepository contributions;

  @Autowired
  private RequestMappingHandlerMapping requestMappingHandlerMapping;

  private long titheId;
  private long settledId;
  private long pendingId;

  @BeforeAll
  void seed() {
    titheId = categories.save(new ContributionCategory(1L, "Tithe",
        ContributionCategory.CategoryType.TITHE, ContributionCategory.Currency.NGN,
        true, null, null)).getId();
    categories.save(new ContributionCategory(1L, "Old Drive",
        ContributionCategory.CategoryType.OFFERING, ContributionCategory.Currency.NGN,
        false, null, null));
    categories.save(new ContributionCategory(2L, "Foreign Offering",
        ContributionCategory.CategoryType.OFFERING, ContributionCategory.Currency.NGN,
        true, null, null));
    settledId = contributions.save(stored(5_000L, Contribution.Currency.NGN, "hist-k1", true)).getId();
    contributions.save(stored(10_000L, Contribution.Currency.NGN, "hist-k2", true));
    contributions.save(stored(200L, Contribution.Currency.USD, "hist-k3", true));
    pendingId = contributions.save(stored(7_000L, Contribution.Currency.NGN, "hist-k4", false)).getId();
  }

  @Test
  void categories_returnActiveScopedShape() throws Exception {
    JsonNode rows = body(get("/contributions/categories").headers(memberAuth()), 200);

    assertEquals(1, rows.size(), "only active categories of the caller church appear");
    JsonNode row = rows.get(0);
    assertFalse(row.path("id").asText().isBlank(), "Category requires id");
    assertFalse(row.path("name").asText().isBlank(), "Category requires name");
    assertFalse(row.path("type").asText().isBlank(), "Category requires type");
    assertTrue(row.path("active").asBoolean(), "Category requires active");
    assertFalse(rows.toString().contains("Foreign Offering"), "foreign church leaked");
    assertFalse(rows.toString().contains("Old Drive"), "inactive category leaked");
  }

  @Test
  void submit_returnsContributionContractShape() throws Exception {
    JsonNode created = submit(titheId, 5_000L, "NGN", "key-" + UUID.randomUUID(), 201);

    assertFalse(created.path("id").asText().isBlank(), "Contribution requires id");
    assertTrue(hasAny(created, "categoryId", "category_id"), "Contribution requires categoryId");
    assertEquals(5_000L, created.path("amountMinor").asLong());
    assertEquals("NGN", created.path("currency").asText());
    assertTrue(STATUSES.contains(created.path("status").asText()));
    assertFalse(created.path("channel").asText().isBlank(),
        "Contribution requires channel (OpenAPI)");
    assertFalse(created.path("createdAt").asText().isBlank(),
        "Contribution requires createdAt (OpenAPI)");
  }

  @Test
  void history_returnsPagedItemsWithPerCurrencyTotals() throws Exception {
    JsonNode page = body(get("/contributions").param("page", "0").param("size", "2")
        .headers(memberAuth()), 200);

    assertEquals(0, page.path("page").asInt());
    assertEquals(2, page.path("size").asInt());
    assertEquals(4, page.path("totalItems").asLong(), "all caller-church records count");
    assertEquals(2, page.path("items").size(), "page size bounds the items");
    assertEquals(15_000L, page.path("totals").path("NGN").asLong());
    assertEquals(200L, page.path("totals").path("USD").asLong());
  }

  @Test
  void receipt_ofSettledContribution_returnsShareableDetails() throws Exception {
    JsonNode receipt = body(get("/contributions/{id}/receipt", settledId)
        .headers(memberAuth()), 200);

    assertFalse(receipt.path("reference").asText().isBlank());
    assertEquals(5_000L, receipt.path("amountMinor").asLong());
    assertEquals("NGN", receipt.path("currency").asText());
    assertFalse(receipt.path("settledAt").asText().isBlank());
    assertEquals("SETTLED", receipt.path("status").asText());
    assertFalse(receipt.path("shareText").asText().isBlank());
  }

  @Test
  void receipt_ofPendingContribution_isRejected() throws Exception {
    mvc.perform(get("/contributions/{id}/receipt", pendingId).headers(memberAuth()))
        .andExpect(status().isConflict());
  }

  @Test
  void dvaInitiate_returnsContributionWithNestedAccount() throws Exception {
    JsonNode issued = initiate(titheId, 5_000L, "NGN", "key-" + UUID.randomUUID(), 201);
    assertFalse(issued.path("id").asText().isBlank(), "Contribution requires id");
    assertFalse(issued.path("createdAt").asText().isBlank(), "Contribution requires createdAt");
    JsonNode account = issued.path("account");
    assertFalse(field(account, "account_number", "accountNumber").isBlank());
    assertFalse(field(account, "bank_name", "bankName").isBlank());
    assertFalse(field(account, "account_name", "accountName").isBlank(), "accountName required");
    assertEquals(5_000L, issued.path("amountMinor").asLong());
    assertEquals("NGN", issued.path("currency").asText());
    assertEquals("pending", issued.path("status").asText());
  }

  @Test
  void manualProofUploadEndpoint_isAbsent() throws Exception {
    boolean mapped = requestMappingHandlerMapping.getHandlerMethods().keySet().stream()
        .map(mapping -> mapping.toString().toLowerCase())
        .anyMatch(pattern -> pattern.contains("proof"));
    assertFalse(mapped, "FR-023 forbids an in-app manual transfer proof upload endpoint");

    int rows = contributions.findByChurchId(1L).size();
    mvc.perform(multipart("/contributions/{id}/proof", settledId)
            .file(new MockMultipartFile("proof", "proof.jpg", "image/jpeg", new byte[] {1}))
            .headers(memberAuth()))
        .andExpect(status().isNotFound());
    assertEquals(rows, contributions.findByChurchId(1L).size(), "no state change");
  }

  private JsonNode submit(long categoryId, long amount, String currency, String key,
      int expected) throws Exception {
    return body(post("/contributions").headers(memberAuth())
        .header("Idempotency-Key", key)
        .contentType(MediaType.APPLICATION_JSON)
        .content(givingBody(categoryId, amount, currency)), expected);
  }

  private JsonNode initiate(long categoryId, long amount, String currency, String key,
      int expected) throws Exception {
    return body(post("/contributions/bank-transfer/initiate").headers(memberAuth())
        .header("Idempotency-Key", key)
        .contentType(MediaType.APPLICATION_JSON)
        .content(givingBody(categoryId, amount, currency)), expected);
  }

  private JsonNode body(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request, int expected) throws Exception {
    MvcResult result = mvc.perform(request).andExpect(status().is(expected)).andReturn();
    return mapper.readTree(result.getResponse().getContentAsString());
  }

  private static String givingBody(long categoryId, long amount, String currency) {
    return "{\"category_id\":" + categoryId + ",\"amountMinor\":" + amount
        + ",\"currency\":\"" + currency + "\"}";
  }

  private static Contribution stored(long amount, Contribution.Currency currency, String key,
      boolean settled) {
    Contribution row = new Contribution(1L, 1L, 1L, amount, currency, key, "ref-" + key);
    if (settled) {
      row.transitionTo(Contribution.Status.SETTLED);
    }
    return row;
  }

  private static boolean hasAny(JsonNode node, String first, String second) {
    return node.hasNonNull(first) || node.hasNonNull(second);
  }

  private static String field(JsonNode node, String first, String second) {
    return hasAny(node, first, second) ? node.path(first).asText(node.path(second).asText())
        : "";
  }

  private static HttpHeaders memberAuth() {
    HttpHeaders headers = new HttpHeaders();
    headers.set("Authorization", MEMBER_TOKEN);
    return headers;
  }

  static void initialize(HttpExchange exchange) {
    respond(exchange, "{\"status\":true,\"data\":{\"authorization_url\":"
        + "\"https://checkout.paystack.test/pay/stub\",\"reference\":\"stub-ref\"}}");
  }

  static void assign(HttpExchange exchange) {
    respond(exchange, "{\"status\":true,\"data\":{\"account_number\":\"0123456789\","
        + "\"bank\":{\"name\":\"Wema Bank\"}}}");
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
