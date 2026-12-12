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
import java.util.concurrent.atomic.AtomicLong;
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
import static org.junit.jupiter.api.Assertions.fail;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

// T023 [US1]: checkout plus verified webhook to settled over real HTTP.
// Flow: seed one NGN tithe category, submit one contribution, deliver one
// signed charge.success webhook, read one settled receipt. The second
// identical webhook changes zero records. Same-key replay returns the
// original. Same key with a changed amount returns 409. Totals carry the
// settled sum only. This test FAILS until T024-T027 land (no controllers).
//
// Test-defined gateway seam (T024/T026 honor these, zero real secrets):
//   paystack.base-url        -> fake gateway started below (real Paystack
//                               paths: POST /transaction/initialize,
//                               GET /transaction/verify/{reference}).
//   paystack.webhook-secret  -> HMAC-SHA512 hex over raw webhook bytes,
//                               sent as X-Paystack-Signature (research.md).
// Security filters stay off per sibling convention; scope and auth denials
// carry their own tests. Canonical status codes stay lowercase
// (pending, settled) per data-model section 5 and OutboxRelay events.
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Testcontainers
class CheckoutFlowTest {

  static final long CHURCH = 7L;
  static final long MEMBER = 901L;
  static final long AMOUNT = 500_000L;
  static final long PENDING_AMOUNT = 250_000L;
  static final String GATEWAY_EVENT = "987654321";
  static final String WEBHOOK_SECRET = "whsec_test_only_no_real_secret";

  static HttpServer paystackStub;
  static final AtomicLong REFERENCES = new AtomicLong();

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contributions_checkout_flow")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @Container
  @ServiceConnection
  static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka-native:3.8.0");

  @DynamicPropertySource
  static void gatewayProps(DynamicPropertyRegistry registry) throws Exception {
    paystackStub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    paystackStub.createContext("/transaction/initialize", CheckoutFlowTest::initialize);
    paystackStub.createContext("/transaction/verify", CheckoutFlowTest::verify);
    paystackStub.start();
    String base = "http://127.0.0.1:" + paystackStub.getAddress().getPort();
    registry.add("paystack.base-url", () -> base);
    registry.add("paystack.webhook-secret", () -> WEBHOOK_SECRET);
    registry.add("paystack.secret-key", () -> "sk_test_only");
    registry.add("paystack.public-key", () -> "pk_test_only");
    registry.add("PAYSTACK_WEBHOOK_SECRET", () -> WEBHOOK_SECRET);
    registry.add("PAYSTACK_SECRET_KEY", () -> "sk_test_only");
    registry.add("PAYSTACK_PUBLIC_KEY", () -> "pk_test_only");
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

  @Test
  void checkoutSettlesExactlyOnceWithReplayAndConflictGuards() throws Exception {
    long categoryId = categories.save(new ContributionCategory(CHURCH, "Tithe",
        ContributionCategory.CategoryType.TITHE,
        ContributionCategory.Currency.NGN, true, null, null)).getId();

    String key = "key-" + UUID.randomUUID();
    JsonNode created = submit(key, AMOUNT, 201);
    assertEquals("pending", created.path("status").asText());
    String id = created.path("id").asText();
    assertFalse(id.isBlank());
    String reference = field(created, "gateway_reference", "gatewayReference");
    assertFalse(reference.isBlank());

    byte[] webhook = webhookBody(reference, AMOUNT);
    assertEquals(200, postWebhook(webhook));
    JsonNode receipt = waitForSettled(id);
    assertEquals(id, receipt.path("id").asText());
    assertEquals(AMOUNT, receipt.path("amountMinor").asLong());
    assertEquals("NGN", receipt.path("currency").asText());
    assertEquals("settled", receipt.path("status").asText());
    assertEquals(reference, field(receipt, "gateway_reference", "gatewayReference"));
    assertEquals(String.valueOf(categoryId), field(receipt, "category_id", "categoryId"));
    assertEquals(1L, settledCount());

    assertEquals(200, postWebhook(webhook));
    assertEquals(1, contributions.findByChurchId(CHURCH).size());
    assertEquals(1L, settledCount());
    assertEquals("settled", readReceipt(id).path("status").asText());
    assertTrue(recons.findByChurchIdAndGatewayEventId(CHURCH, GATEWAY_EVENT).isPresent());

    JsonNode replay = submit(key, AMOUNT, 200);
    assertEquals(id, replay.path("id").asText());
    assertEquals(1, contributions.findByChurchId(CHURCH).size());

    assertEquals(409, submitRaw(key, AMOUNT + 1).getResponse().getStatus());
    assertEquals(1, contributions.findByChurchId(CHURCH).size());

    JsonNode pending = submit("key-" + UUID.randomUUID(), PENDING_AMOUNT, 201);
    assertEquals("pending", pending.path("status").asText());

    MvcResult totals = mvc.perform(get("/admin/contributions/totals")
        .principal(adminCaller())).andReturn();
    assertEquals(200, totals.getResponse().getStatus());
    JsonNode body = mapper.readTree(totals.getResponse().getContentAsString());
    assertEquals(AMOUNT, body.path("NGN").asLong());
  }

  JsonNode submit(String key, long amount, int expected) throws Exception {
    MvcResult result = submitRaw(key, amount);
    assertEquals(expected, result.getResponse().getStatus());
    return mapper.readTree(result.getResponse().getContentAsString());
  }

  MvcResult submitRaw(String key, long amount) throws Exception {
    long categoryId = categories.findByChurchIdAndActive(CHURCH, true).get(0).getId();
    String json = ("{\"church_id\":%d,\"category_id\":%d,\"member_id\":%d,"
        + "\"amountMinor\":%d,\"currency\":\"NGN\"}")
        .formatted(CHURCH, categoryId, MEMBER, amount);
    return mvc.perform(post("/contributions")
        .principal(memberCaller())
        .contentType(MediaType.APPLICATION_JSON)
        .header("Idempotency-Key", key)
        .content(json)).andReturn();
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

  JsonNode waitForSettled(String id) throws Exception {
    long deadline = System.currentTimeMillis() + 30_000L;
    while (System.currentTimeMillis() < deadline) {
      JsonNode receipt = readReceipt(id);
      if ("settled".equals(receipt.path("status").asText())) {
        return receipt;
      }
      Thread.sleep(250L);
    }
    fail("contribution " + id + " never reached settled");
    throw new IllegalStateException("unreachable");
  }

  JsonNode readReceipt(String id) throws Exception {
    MvcResult result = mvc.perform(get("/contributions/{id}", id)
        .principal(memberCaller())).andReturn();
    assertEquals(200, result.getResponse().getStatus());
    return mapper.readTree(result.getResponse().getContentAsString());
  }

  long settledCount() {
    return contributions.findByChurchId(CHURCH).stream()
        .filter(row -> row.getStatus() == Contribution.Status.SETTLED)
        .count();
  }

  static TestingAuthenticationToken memberCaller() {
    TestingAuthenticationToken token = new TestingAuthenticationToken(
        "member-" + MEMBER, null, "ROLE_MEMBER_" + CHURCH);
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

  static byte[] webhookBody(String reference, long amount) {
    String json = ("{\"event\":\"charge.success\",\"data\":{\"id\":%s,\"reference\":\"%s\","
        + "\"amount\":%d,\"currency\":\"NGN\",\"status\":\"success\","
        + "\"gateway_response\":\"Successful\"}}").formatted(GATEWAY_EVENT, reference, amount);
    return json.getBytes(StandardCharsets.UTF_8);
  }

  static void initialize(HttpExchange exchange) {
    respond(exchange, "{\"status\":true,\"message\":\"Authorization URL created\","
        + "\"data\":{\"authorization_url\":\"https://checkout.paystack.test/pay/"
        + "stub-ref-" + REFERENCES.incrementAndGet()
        + "\",\"access_code\":\"stub-acc\",\"reference\":\"stub-ref-"
        + REFERENCES.get() + "\"}}");
  }

  static void verify(HttpExchange exchange) {
    String path = exchange.getRequestURI().getPath();
    String reference = path.substring(path.lastIndexOf('/') + 1);
    respond(exchange, "{\"status\":true,\"message\":\"Verification successful\","
        + "\"data\":{\"id\":" + GATEWAY_EVENT + ",\"reference\":\"" + reference + "\","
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
