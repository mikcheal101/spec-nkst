package contrib.integration;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import contrib.repository.PaymentReconciliationRepository;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

// Bank-transfer webhook forgery negatives: forged or missing HMAC signatures
// are rejected with 401 NO_IDENTITY, the initiated transfer stays pending,
// and no reconciliation row is recorded for the forged event.
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BankTransferWebhookForgeryTest {

  static final long CHURCH = 23L;
  static final long MEMBER = 707L;
  static final long AMOUNT = 500_000L;
  static final String WEBHOOK_SECRET = "whsec_bank_forgery_test_only";

  static HttpServer gatewayStub;

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contributions_bank_transfer_forgery")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @Container
  @ServiceConnection
  static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka-native:3.8.0");

  @DynamicPropertySource
  static void gatewayProps(DynamicPropertyRegistry registry) throws Exception {
    gatewayStub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    gatewayStub.createContext("/transaction/initialize", BankTransferWebhookForgeryTest::initialize);
    gatewayStub.createContext("/transaction/verify", BankTransferWebhookForgeryTest::verify);
    gatewayStub.createContext("/dedicated_account/assign", BankTransferWebhookForgeryTest::assign);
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

  @Autowired
  PaymentReconciliationRepository recons;

  @BeforeAll
  void seed() {
    categories.save(new ContributionCategory(CHURCH, "Offering",
        ContributionCategory.CategoryType.OFFERING,
        ContributionCategory.Currency.NGN, true, null, null));
  }

  @Test
  void badSignatureLeavesPendingWithEmptyReconLookup() throws Exception {
    JsonNode issued = initiate("key-" + UUID.randomUUID(), AMOUNT, 201);
    String id = field(issued, "contribution_id", "contributionId");
    String reference = field(issued, "reference", "gateway_reference");
    String eventId = "evt-bt-forge-" + UUID.randomUUID();

    MvcResult denied = mvc.perform(post("/internal/webhooks/paystack")
        .contentType(MediaType.APPLICATION_JSON)
        .header("X-Paystack-Signature", sign(transferBody(eventId, reference, AMOUNT),
            "wrong-secret"))
        .content(transferBody(eventId, reference, AMOUNT))).andReturn();

    assertEquals(401, denied.getResponse().getStatus());
    JsonNode denial = mapper.readTree(denied.getResponse().getContentAsString());
    assertEquals("NO_IDENTITY", denial.path("code").asText());
    assertFalse(denial.path("correlationId").asText().isBlank());
    assertEquals("pending", readReceipt(id).path("status").asText());
    assertEquals(1, contributions.findByChurchId(CHURCH).stream()
        .filter(row -> reference.equals(row.getGatewayReference())).count());
    assertTrue(recons.findByChurchIdAndGatewayEventId(CHURCH, eventId).isEmpty());
  }

  @Test
  void missingSignatureHeaderIsRejectedWith401() throws Exception {
    JsonNode issued = initiate("key-" + UUID.randomUUID(), AMOUNT, 201);
    String id = field(issued, "contribution_id", "contributionId");
    String reference = field(issued, "reference", "gateway_reference");
    String eventId = "evt-bt-missing-" + UUID.randomUUID();

    MvcResult denied = mvc.perform(post("/internal/webhooks/paystack")
        .contentType(MediaType.APPLICATION_JSON)
        .content(transferBody(eventId, reference, AMOUNT))).andReturn();

    assertEquals(401, denied.getResponse().getStatus());
    JsonNode denial = mapper.readTree(denied.getResponse().getContentAsString());
    assertEquals("NO_IDENTITY", denial.path("code").asText());
    assertEquals("pending", readReceipt(id).path("status").asText());
    assertEquals(1, contributions.findByChurchId(CHURCH).stream()
        .filter(row -> reference.equals(row.getGatewayReference())).count());
    assertTrue(recons.findByChurchIdAndGatewayEventId(CHURCH, eventId).isEmpty());
  }

  JsonNode initiate(String key, long amount, int expected) throws Exception {
    long categoryId = categories.findByChurchIdAndActive(CHURCH, true).get(0).getId();
    String json = "{\"church_id\":%d,\"category_id\":%d,\"member_id\":%d,"
        .formatted(CHURCH, categoryId, MEMBER)
        + "\"amountMinor\":%d,\"currency\":\"NGN\"}".formatted(amount);
    MvcResult result = mvc.perform(post("/contributions/bank-transfer/initiate")
        .principal(memberCaller())
        .contentType(MediaType.APPLICATION_JSON)
        .header("Idempotency-Key", key)
        .content(json)).andReturn();
    assertEquals(expected, result.getResponse().getStatus());
    return mapper.readTree(result.getResponse().getContentAsString());
  }

  JsonNode readReceipt(String id) throws Exception {
    MvcResult result = mvc.perform(get("/contributions/{id}", id)
        .principal(memberCaller())).andReturn();
    assertEquals(200, result.getResponse().getStatus());
    return mapper.readTree(result.getResponse().getContentAsString());
  }

  static TestingAuthenticationToken memberCaller() {
    TestingAuthenticationToken token = new TestingAuthenticationToken(
        "member-" + MEMBER, null, "ROLE_MEMBER_" + CHURCH);
    token.setAuthenticated(true);
    return token;
  }

  static String field(JsonNode node, String first, String second) {
    if (node.hasNonNull(first) && !node.path(first).asText().isBlank()) {
      return node.path(first).asText();
    }
    return node.path(second).asText();
  }

  static String sign(byte[] body, String secret) throws Exception {
    Mac mac = Mac.getInstance("HmacSHA512");
    mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
    return HexFormat.of().formatHex(mac.doFinal(body));
  }

  static byte[] transferBody(String eventId, String reference, long amount) {
    String json = "{\"event\":\"charge.success\",\"data\":{\"id\":\"%s\",\"reference\":\"%s\","
        .formatted(eventId, reference)
        + "\"amount\":%d,\"currency\":\"NGN\",\"status\":\"success\","
        .formatted(amount)
        + "\"gateway_response\":\"Successful\"}}";
    return json.getBytes(StandardCharsets.UTF_8);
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
        + "\"data\":{\"id\":11223344,\"reference\":\"" + reference + "\","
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
