package contrib.integration;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.domain.PaymentReconciliation;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import contrib.repository.PaymentReconciliationRepository;
import contrib.service.ReversalService;
import contrib.service.SettlementTimeoutService;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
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

// T049 [US4]: bank-transfer giving end to end over real HTTP: issue, settle,
// replay, mismatch hold, 24h failure, then refund reversal.
// Gateway seam (zero real secrets): paystack.base-url points at the stub below;
// webhooks carry HMAC-SHA512 hex in X-Paystack-Signature and the refund uses
// ReversalService.REFUND_EVENT_NAME. Security filters stay off; statuses stay
// lowercase.
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Testcontainers
class BankTransferFlowTest {

  static final long CHURCH = 13L;
  static final long MEMBER = 707L;
  static final long AMOUNT = 500_000L;
  static final String SETTLE_EVENT = "7654321";
  static final String MISMATCH_EVENT = "7654322";
  static final String REFUND_EVENT = "7654323";
  static final String WEBHOOK_SECRET = "whsec_test_only_no_real_secret";

  static HttpServer gatewayStub;

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contributions_bank_transfer_flow")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @Container
  @ServiceConnection
  static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka-native:3.8.0");

  @DynamicPropertySource
  static void gatewayProps(DynamicPropertyRegistry registry) throws Exception {
    gatewayStub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    gatewayStub.createContext("/transaction/initialize", BankTransferFlowTest::initialize);
    gatewayStub.createContext("/transaction/verify", BankTransferFlowTest::verify);
    gatewayStub.createContext("/dedicated_account/assign", BankTransferFlowTest::assign);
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
    registry.add("PAYSTACK_WEBHOOK_SECRET", () -> WEBHOOK_SECRET);
    registry.add("PAYSTACK_SECRET_KEY", () -> "sk_test_only");
    registry.add("PAYSTACK_PUBLIC_KEY", () -> "pk_test_only");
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

  @Autowired
  SettlementTimeoutService timeouts;

  @Test
  void bankTransferSettlesExactlyOnceThenReverses() throws Exception {
    categories.save(new ContributionCategory(CHURCH, "Offering",
        ContributionCategory.CategoryType.OFFERING,
        ContributionCategory.Currency.NGN, true, null, null));

    JsonNode issued = initiate("key-" + UUID.randomUUID(), AMOUNT, 201);
    String id = field(issued, "contribution_id", "contributionId");
    assertFalse(id.isBlank());
    String reference = field(issued, "reference", "gateway_reference");
    assertFalse(reference.isBlank());
    assertFalse(field(issued, "account_number", "accountNumber").isBlank());
    assertFalse(field(issued, "bank_name", "bankName").isBlank());
    assertEquals(AMOUNT, issued.path("amountMinor").asLong());
    assertEquals("NGN", issued.path("currency").asText());

    assertEquals(200, postWebhook(transferBody("charge.success", SETTLE_EVENT, reference, AMOUNT)));
    JsonNode receipt = waitForStatus(id, "settled");
    assertEquals(AMOUNT, receipt.path("amountMinor").asLong());
    assertEquals("settled", receipt.path("status").asText());
    assertEquals(reference, field(receipt, "gateway_reference", "gatewayReference"));

    int rows = contributions.findByChurchId(CHURCH).size();
    assertEquals(200, postWebhook(transferBody("charge.success", SETTLE_EVENT, reference, AMOUNT)));
    assertEquals(rows, contributions.findByChurchId(CHURCH).size());
    assertEquals("settled", readReceipt(id).path("status").asText());
    assertTrue(recons.findByChurchIdAndGatewayEventId(CHURCH, SETTLE_EVENT).isPresent());

    MvcResult totals = mvc.perform(get("/admin/contributions/totals").principal(adminCaller()))
        .andReturn();
    assertEquals(200, totals.getResponse().getStatus());
    assertEquals(AMOUNT, mapper.readTree(totals.getResponse().getContentAsString()).path("NGN").asLong());

    JsonNode issuedMismatch = initiate("key-" + UUID.randomUUID(), AMOUNT, 201);
    String mismatchId = field(issuedMismatch, "contribution_id", "contributionId");
    String mismatchReference = field(issuedMismatch, "reference", "gateway_reference");
    assertEquals(200,
        postWebhook(transferBody("charge.success", MISMATCH_EVENT, mismatchReference, AMOUNT + 1)));
    assertEquals("pending", readReceipt(mismatchId).path("status").asText());
    assertEquals(PaymentReconciliation.MatchResult.MISMATCHED,
        awaitRecon(CHURCH, MISMATCH_EVENT).getMatchResult());

    JsonNode issuedStale = initiate("key-" + UUID.randomUUID(), AMOUNT, 201);
    String staleId = field(issuedStale, "contribution_id", "contributionId");
    Contribution stale = contributions.findByChurchIdAndId(CHURCH, Long.parseLong(staleId))
        .orElseThrow();
    assertTrue(timeouts.expireIfStale(stale, Instant.now().plus(Duration.ofHours(25))));
    assertEquals("failed", readReceipt(staleId).path("status").asText());

    assertEquals(200,
        postWebhook(transferBody(ReversalService.REFUND_EVENT_NAME, REFUND_EVENT, reference, AMOUNT)));
    assertEquals("reversed", waitForStatus(id, "reversed").path("status").asText());
    MvcResult afterRefund = mvc.perform(get("/admin/contributions/totals").principal(adminCaller()))
        .andReturn();
    assertEquals(200, afterRefund.getResponse().getStatus());
    assertEquals(0L,
        mapper.readTree(afterRefund.getResponse().getContentAsString()).path("NGN").asLong());
  }

  PaymentReconciliation awaitRecon(long churchId, String eventId) throws InterruptedException {
    for (int i = 0; i < 40; i++) {
      var found = recons.findByChurchIdAndGatewayEventId(churchId, eventId);
      if (found.isPresent()) {
        return found.get();
      }
      Thread.sleep(250);
    }
    throw new AssertionError("no reconciliation for event " + eventId);
  }

  JsonNode initiate(String key, long amount, int expected) throws Exception {
    long categoryId = categories.findByChurchIdAndActive(CHURCH, true).get(0).getId();
    String json = "{\"church_id\":%d,\"category_id\":%d,\"member_id\":%d,"
        .formatted(CHURCH, categoryId, MEMBER)
        + "\"amountMinor\":%d,\"currency\":\"NGN\"}".formatted(amount);
    MvcResult result = mvc.perform(post("/contributions/bank-transfer/initiate")
        .principal(memberCaller()).contentType(MediaType.APPLICATION_JSON)
        .header("Idempotency-Key", key).content(json)).andReturn();
    assertEquals(expected, result.getResponse().getStatus());
    return mapper.readTree(result.getResponse().getContentAsString());
  }

  int postWebhook(byte[] body) throws Exception {
    Mac mac = Mac.getInstance("HmacSHA512");
    mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
    String signature = HexFormat.of().formatHex(mac.doFinal(body));
    MvcResult result = mvc.perform(post("/internal/webhooks/paystack")
        .contentType(MediaType.APPLICATION_JSON).header("X-Paystack-Signature", signature)
        .content(body)).andReturn();
    return result.getResponse().getStatus();
  }

  JsonNode waitForStatus(String id, String want) throws Exception {
    long deadline = System.currentTimeMillis() + 30_000L;
    while (System.currentTimeMillis() < deadline) {
      JsonNode receipt = readReceipt(id);
      if (want.equals(receipt.path("status").asText())) {
        return receipt;
      }
      Thread.sleep(250L);
    }
    throw new IllegalStateException("contribution " + id + " never reached " + want);
  }

  JsonNode readReceipt(String id) throws Exception {
    MvcResult result = mvc.perform(get("/contributions/{id}", id).principal(memberCaller()))
        .andReturn();
    assertEquals(200, result.getResponse().getStatus());
    return mapper.readTree(result.getResponse().getContentAsString());
  }

  static TestingAuthenticationToken memberCaller() {
    TestingAuthenticationToken token =
        new TestingAuthenticationToken("member-" + MEMBER, null, "ROLE_MEMBER_" + CHURCH);
    token.setAuthenticated(true);
    return token;
  }

  static TestingAuthenticationToken adminCaller() {
    TestingAuthenticationToken token = new TestingAuthenticationToken(
        "admin-" + CHURCH, null, "ROLE_CHURCH_" + CHURCH, "ROLE_CHURCH_ADMIN");
    token.setAuthenticated(true);
    return token;
  }

  static String field(JsonNode node, String first, String second) {
    if (node.hasNonNull(first) && !node.path(first).asText().isBlank()) {
      return node.path(first).asText();
    }
    return node.path(second).asText();
  }

  static byte[] transferBody(String event, String gatewayEventId, String reference, long amount) {
    String json = "{\"event\":\"%s\",\"data\":{\"id\":%s,\"reference\":\"%s\","
        .formatted(event, gatewayEventId, reference)
        + "\"amount\":%d,\"currency\":\"NGN\",\"status\":\"success\",".formatted(amount)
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
        + "\"data\":{\"id\":" + SETTLE_EVENT + ",\"reference\":\"" + reference + "\","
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
