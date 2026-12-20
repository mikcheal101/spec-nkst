package contrib.integration;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

// Bank-transfer idempotency conflicts: reusing a key with a changed payload
// is rejected with 409 KEY conflict and keeps exactly one row, while the
// same key in another church starts a fresh 201 submission.
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BankTransferIdempotencyConflictTest {

  static final long CHURCH_A = 33L;
  static final long CHURCH_B = 34L;
  static final long MEMBER = 707L;
  static final long AMOUNT = 500_000L;
  static final String WEBHOOK_SECRET = "whsec_bank_idem_test_only";

  static HttpServer gatewayStub;

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contributions_bank_idem_conflict")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @Container
  @ServiceConnection
  static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka-native:3.8.0");

  @DynamicPropertySource
  static void gatewayProps(DynamicPropertyRegistry registry) throws Exception {
    gatewayStub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    gatewayStub.createContext("/transaction/initialize",
        BankTransferIdempotencyConflictTest::initialize);
    gatewayStub.createContext("/transaction/verify",
        BankTransferIdempotencyConflictTest::verify);
    gatewayStub.createContext("/dedicated_account/assign",
        BankTransferIdempotencyConflictTest::assign);
    gatewayStub.start();
    String base = "http://127.0.0.1:" + gatewayStub.getAddress().getPort();
    registry.add("paystack.base-url", () -> base);
    registry.add("paystack.webhook-secret", () -> WEBHOOK_SECRET);
    registry.add("paystack.secret-key", () -> "sk_test_only");
    registry.add("paystack.dedicated-account.preferred-bank", () -> "test-bank");
    registry.add("paystack.dedicated-account.customer-email", () -> "member@example.test");
    registry.add("paystack.dedicated-account.customer-first-name", () -> "Member");
    registry.add("paystack.dedicated-account.customer-last-name", () -> "Test");
    registry.add("paystack.dedicated-account.customer-phone", () -> "+2348000000000");
    registry.add("paystack.public-key", () -> "pk_test_only");
  }

  @AfterAll
  static void stopStub() {
    if (gatewayStub != null) {
      gatewayStub.stop(0);
    }
  }

  @Autowired
  MockMvc mvc;

  @Autowired
  ObjectMapper mapper;

  @Autowired
  ContributionCategoryRepository categories;

  @Autowired
  ContributionRepository contributions;

  @BeforeAll
  void seed() {
    categories.save(new ContributionCategory(CHURCH_A, "Offering",
        ContributionCategory.CategoryType.OFFERING,
        ContributionCategory.Currency.NGN, true, null, null));
    categories.save(new ContributionCategory(CHURCH_B, "Offering",
        ContributionCategory.CategoryType.OFFERING,
        ContributionCategory.Currency.NGN, true, null, null));
  }

  @Test
  void reusedKeyWithNewPayload_conflicts409WithOneRow() throws Exception {
    String key = "key-" + UUID.randomUUID();
    JsonNode first = initiate(CHURCH_A, key, AMOUNT, 201);
    assertEquals("pending", first.path("status").asText());

    MvcResult conflict = initiateRaw(CHURCH_A, key, AMOUNT + 1);
    assertEquals(409, conflict.getResponse().getStatus());
    JsonNode denial = mapper.readTree(conflict.getResponse().getContentAsString());
    assertEquals("REFERENCE_CONFLICT", denial.path("code").asText());
    assertEquals("Idempotency key was already used with a different request payload.",
        denial.path("message").asText());
    assertFalse(denial.path("correlationId").asText().isBlank());

    List<Contribution> rows = contributions.findByChurchId(CHURCH_A);
    assertEquals(1, rows.stream().filter(row -> key.equals(row.getIdempotencyKey())).count());
    Contribution row = contributions.findByChurchIdAndId(CHURCH_A,
        Long.valueOf(first.path("id").asText())).orElseThrow();
    assertEquals(first.path("id").asText(), String.valueOf(row.getId()));
    assertEquals(AMOUNT, row.getAmountMinor());
    assertEquals(Contribution.Status.PENDING, row.getStatus());
  }

  @Test
  void sameKeyInDifferentChurch_startsFresh201() throws Exception {
    String key = "key-" + UUID.randomUUID();
    JsonNode churchA = initiate(CHURCH_A, key, AMOUNT, 201);
    JsonNode churchB = initiate(CHURCH_B, key, AMOUNT, 201);

    String idA = churchA.path("id").asText();
    String idB = churchB.path("id").asText();
    assertFalse(idA.isBlank());
    assertFalse(idB.isBlank());
    assertNotEquals(idA, idB);
    assertEquals("pending", churchA.path("status").asText());
    assertEquals("pending", churchB.path("status").asText());

    List<Contribution> rowsA = contributions.findByChurchId(CHURCH_A);
    List<Contribution> rowsB = contributions.findByChurchId(CHURCH_B);
    assertTrue(rowsA.stream().anyMatch(row -> String.valueOf(row.getId()).equals(idA)));
    assertTrue(rowsB.stream().anyMatch(row -> String.valueOf(row.getId()).equals(idB)));
    assertTrue(rowsA.stream().noneMatch(row -> String.valueOf(row.getId()).equals(idB)));
    assertTrue(rowsB.stream().noneMatch(row -> String.valueOf(row.getId()).equals(idA)));
  }

  JsonNode initiate(long churchId, String key, long amount, int expected) throws Exception {
    MvcResult result = initiateRaw(churchId, key, amount);
    assertEquals(expected, result.getResponse().getStatus());
    return mapper.readTree(result.getResponse().getContentAsString());
  }

  MvcResult initiateRaw(long churchId, String key, long amount) throws Exception {
    long categoryId = categories.findByChurchIdAndActive(churchId, true).get(0).getId();
    String json = "{\"church_id\":%d,\"category_id\":%d,\"member_id\":%d,"
        .formatted(churchId, categoryId, MEMBER)
        + "\"amountMinor\":%d,\"currency\":\"NGN\"}".formatted(amount);
    return mvc.perform(post("/contributions/bank-transfer/initiate")
        .principal(memberCaller(churchId))
        .contentType(MediaType.APPLICATION_JSON)
        .header("Idempotency-Key", key)
        .content(json)).andReturn();
  }

  static TestingAuthenticationToken memberCaller(long churchId) {
    TestingAuthenticationToken token = new TestingAuthenticationToken(
        "member-" + MEMBER, null, "ROLE_MEMBER_" + churchId);
    token.setAuthenticated(true);
    return token;
  }

  static void initialize(HttpExchange exchange) {
    respond(exchange, "{\"status\":true,\"message\":\"Authorization URL created\","
        + "\"data\":{\"authorization_url\":\"https://checkout.paystack.test/pay/stub\","
        + "\"access_code\":\"stub-acc\",\"reference\":\"stub-ref\"}}");
  }

  static void verify(HttpExchange exchange) {
    String path = exchange.getRequestURI().getPath();
    String reference = path.substring(path.lastIndexOf('/') + 1);
    respond(exchange, "{\"status\":true,\"message\":\"Verification successful\","
        + "\"data\":{\"id\":99887766,\"reference\":\"" + reference + "\","
        + "\"amount\":" + AMOUNT + ",\"currency\":\"NGN\",\"status\":\"success\","
        + "\"gateway_response\":\"Successful\"}}");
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
