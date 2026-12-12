package contrib.integration;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.domain.PaymentReconciliation;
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
import static org.junit.jupiter.api.Assertions.fail;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

// Checkout webhook isolation: a valid delivery settles with a full receipt,
// an unknown (wrong-church) reference settles nothing anywhere, and a repeat
// delivery under the same gateway event keeps the original amount with a
// single reconciliation row.
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CheckoutWebhookIsolationTest {

  static final long CHURCH_A = 27L;
  static final long CHURCH_B = 28L;
  static final long MEMBER = 901L;
  static final long AMOUNT = 500_000L;
  static final String WEBHOOK_SECRET = "whsec_isolation_test_only";

  static HttpServer paystackStub;

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contributions_checkout_isolation")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @Container
  @ServiceConnection
  static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka-native:3.8.0");

  @DynamicPropertySource
  static void gatewayProps(DynamicPropertyRegistry registry) throws Exception {
    paystackStub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    paystackStub.createContext("/transaction/initialize", CheckoutWebhookIsolationTest::initialize);
    paystackStub.createContext("/transaction/verify", CheckoutWebhookIsolationTest::verify);
    paystackStub.start();
    String base = "http://127.0.0.1:" + paystackStub.getAddress().getPort();
    registry.add("paystack.base-url", () -> base);
    registry.add("paystack.webhook-secret", () -> WEBHOOK_SECRET);
    registry.add("paystack.secret-key", () -> "sk_test_only");
    registry.add("paystack.public-key", () -> "pk_test_only");
  }

  @AfterAll
  static void stopStub() {
    if (paystackStub != null) {
      paystackStub.stop(0);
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
    categories.save(new ContributionCategory(CHURCH_A, "Tithe",
        ContributionCategory.CategoryType.TITHE,
        ContributionCategory.Currency.NGN, true, null, null));
  }

  @Test
  void receiptAfterSettle_showsAmountCurrencyCategory() throws Exception {
    JsonNode created = submit(CHURCH_A, "key-" + UUID.randomUUID(), AMOUNT, 201);
    String id = created.path("id").asText();
    String reference = field(created, "gateway_reference", "gatewayReference");
    String eventId = "evt-rcpt-" + UUID.randomUUID();

    assertEquals(200, postWebhook(webhookBody(reference, AMOUNT, eventId)));

    JsonNode receipt = waitForSettled(CHURCH_A, id, eventId);
    assertEquals("settled", receipt.path("status").asText());
    assertEquals(AMOUNT, receipt.path("amountMinor").asLong());
    assertEquals("NGN", receipt.path("currency").asText());
    assertEquals(categoryId(CHURCH_A), receipt.path("category_id").asLong());
    assertEquals(reference, field(receipt, "gateway_reference", "gatewayReference"));
    assertEquals(1L, contributions.findByChurchId(CHURCH_A).stream()
        .filter(row -> reference.equals(row.getGatewayReference())).count());
    assertEquals(PaymentReconciliation.MatchResult.MATCHED,
        recons.findByChurchIdAndGatewayEventId(CHURCH_A, eventId).orElseThrow()
            .getMatchResult());
  }

  @Test
  void unknownReferenceSettlesNothingAnywhere() throws Exception {
    JsonNode created = submit(CHURCH_A, "key-" + UUID.randomUUID(), AMOUNT, 201);
    String id = created.path("id").asText();
    String unknownReference = "ref-unknown-" + UUID.randomUUID();
    String unknownEvent = "evt-unknown-" + UUID.randomUUID();

    assertEquals(200, postWebhook(webhookBody(unknownReference, AMOUNT, unknownEvent)));

    assertEquals("pending", readReceipt(CHURCH_A, id).path("status").asText());
    assertTrue(contributions.findByChurchIdAndGatewayReference(CHURCH_A, unknownReference)
        .isEmpty());
    assertEquals(Contribution.Status.PENDING, contributions
        .findByChurchIdAndId(CHURCH_A, Long.valueOf(id)).orElseThrow().getStatus());
    assertTrue(recons.findByChurchIdAndGatewayEventId(CHURCH_A, unknownEvent).isEmpty());
    assertTrue(contributions.findByChurchId(CHURCH_B).isEmpty());

    MvcResult totals = mvc.perform(get("/admin/contributions/totals")
        .principal(adminCaller(CHURCH_B))).andReturn();
    assertEquals(200, totals.getResponse().getStatus());
    assertEquals(0, mapper.readTree(totals.getResponse().getContentAsString()).size());
  }

  @Test
  void sameEventIdWithNewAmount_keepsOriginalAmountWithSingleReconRow() throws Exception {
    JsonNode created = submit(CHURCH_A, "key-" + UUID.randomUUID(), AMOUNT, 201);
    String id = created.path("id").asText();
    String reference = field(created, "gateway_reference", "gatewayReference");
    String eventId = "evt-replay-" + UUID.randomUUID();

    assertEquals(200, postWebhook(webhookBody(reference, AMOUNT, eventId)));
    waitForSettled(CHURCH_A, id, eventId);

    assertEquals(200, postWebhook(webhookBody(reference, AMOUNT + 1, eventId)));

    JsonNode receipt = readReceipt(CHURCH_A, id);
    assertEquals("settled", receipt.path("status").asText());
    assertEquals(AMOUNT, receipt.path("amountMinor").asLong());
    assertEquals(1L, contributions.findByChurchId(CHURCH_A).stream()
        .filter(row -> reference.equals(row.getGatewayReference())).count());
    assertEquals(1L, recons.findForReview(CHURCH_A, null, null, null).stream()
        .filter(row -> eventId.equals(row.getGatewayEventId())).count());
    assertEquals(PaymentReconciliation.MatchResult.MATCHED,
        recons.findByChurchIdAndGatewayEventId(CHURCH_A, eventId).orElseThrow()
            .getMatchResult());
  }

  long categoryId(long churchId) {
    return categories.findByChurchIdAndActive(churchId, true).get(0).getId();
  }

  JsonNode submit(long churchId, String key, long amount, int expected) throws Exception {
    String json = ("{\"church_id\":%d,\"category_id\":%d,\"member_id\":%d,"
        + "\"amountMinor\":%d,\"currency\":\"NGN\"}")
        .formatted(churchId, categoryId(churchId), MEMBER, amount);
    MvcResult result = mvc.perform(post("/contributions")
        .principal(memberCaller(churchId))
        .contentType(MediaType.APPLICATION_JSON)
        .header("Idempotency-Key", key)
        .content(json)).andReturn();
    assertEquals(expected, result.getResponse().getStatus());
    return mapper.readTree(result.getResponse().getContentAsString());
  }

  int postWebhook(byte[] body) throws Exception {
    Mac mac = Mac.getInstance("HmacSHA512");
    mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
    String signature = HexFormat.of().formatHex(mac.doFinal(body));
    MvcResult result = mvc.perform(post("/internal/webhooks/paystack")
        .contentType(MediaType.APPLICATION_JSON)
        .header("X-Paystack-Signature", signature)
        .content(body)).andReturn();
    return result.getResponse().getStatus();
  }

  JsonNode waitForSettled(long churchId, String id, String eventId) throws Exception {
    long deadline = System.currentTimeMillis() + 30_000L;
    while (System.currentTimeMillis() < deadline) {
      JsonNode receipt = readReceipt(churchId, id);
      boolean reconReady = recons.findByChurchIdAndGatewayEventId(churchId, eventId).isPresent();
      if ("settled".equals(receipt.path("status").asText()) && reconReady) {
        return receipt;
      }
      Thread.sleep(250L);
    }
    fail("contribution " + id + " never reached settled");
    throw new IllegalStateException("unreachable");
  }

  JsonNode readReceipt(long churchId, String id) throws Exception {
    MvcResult result = mvc.perform(get("/contributions/{id}", id)
        .principal(memberCaller(churchId))).andReturn();
    assertEquals(200, result.getResponse().getStatus());
    return mapper.readTree(result.getResponse().getContentAsString());
  }

  static TestingAuthenticationToken memberCaller(long churchId) {
    TestingAuthenticationToken token = new TestingAuthenticationToken(
        "member-" + MEMBER, null, "ROLE_MEMBER_" + churchId);
    token.setAuthenticated(true);
    return token;
  }

  static TestingAuthenticationToken adminCaller(long churchId) {
    TestingAuthenticationToken token = new TestingAuthenticationToken(
        "admin-" + churchId, null, "ROLE_CHURCH_" + churchId, "ROLE_CHURCH_ADMIN");
    token.setAuthenticated(true);
    return token;
  }

  static String field(JsonNode node, String first, String second) {
    if (node.hasNonNull(first) && !node.path(first).asText().isBlank()) {
      return node.path(first).asText();
    }
    return node.path(second).asText();
  }

  static byte[] webhookBody(String reference, long amount, String eventId) {
    String json = ("{\"event\":\"charge.success\",\"data\":{\"id\":\"%s\",\"reference\":\"%s\","
        + "\"amount\":%d,\"currency\":\"NGN\",\"status\":\"success\","
        + "\"gateway_response\":\"Successful\"}}").formatted(eventId, reference, amount);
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
        + "\"data\":{\"id\":44556677,\"reference\":\"" + reference + "\","
        + "\"amount\":" + AMOUNT + ",\"currency\":\"NGN\",\"status\":\"success\","
        + "\"gateway_response\":\"Successful\"}}");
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
