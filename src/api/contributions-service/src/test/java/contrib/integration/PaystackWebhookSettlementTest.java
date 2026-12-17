package contrib.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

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
import java.util.concurrent.atomic.AtomicLong;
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

/**
 * T047 [US2] signed Paystack webhook settlement (FR-023, FR-027, FR-029).
 * A pending intent moves to settled only after a signed, gateway-verified
 * charge.success. Duplicate and forged deliveries change zero records.
 * The receipt is served only after settlement.
 *
 * <p>Red-first: the receipt endpoint is not mapped, so both receipt
 * assertions fail with 404 instead of the contracted 409 or 200.
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PaystackWebhookSettlementTest {

  static final long CHURCH = 23L;
  static final long MEMBER = 921L;
  static final long AMOUNT = 30_000L;
  static final String WEBHOOK_SECRET = "whsec_settlement_test_only";
  static final AtomicLong VERIFY_CALLS = new AtomicLong();

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contributions_webhook_settlement")
      .withUsername("root")
      .withPassword("test");

  @Container
  @ServiceConnection
  static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka-native:3.8.0");

  static HttpServer paystackStub;

  @DynamicPropertySource
  static void gatewayProps(DynamicPropertyRegistry registry) throws Exception {
    paystackStub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    paystackStub.createContext("/transaction/initialize", exchange ->
        respond(exchange, "{\"status\":true,\"data\":{\"authorization_url\":"
            + "\"https://checkout.paystack.test/pay/stub\",\"reference\":\"stub-ref\"}}"));
    paystackStub.createContext("/transaction/verify", exchange -> {
      VERIFY_CALLS.incrementAndGet();
      String path = exchange.getRequestURI().getPath();
      String reference = path.substring(path.lastIndexOf('/') + 1);
      respond(exchange, "{\"status\":true,\"data\":{\"status\":\"success\","
          + "\"reference\":\"" + reference + "\",\"amount\":" + AMOUNT
          + ",\"currency\":\"NGN\"}}");
    });
    paystackStub.start();
    String base = "http://127.0.0.1:" + paystackStub.getAddress().getPort();
    registry.add("paystack.base-url", () -> base);
    registry.add("paystack.secret-key", () -> "sk_test_only");
    registry.add("paystack.webhook-secret", () -> WEBHOOK_SECRET);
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
  private PaymentReconciliationRepository recons;

  private long categoryId;

  @BeforeAll
  void seed() {
    categoryId = categories.save(new ContributionCategory(CHURCH, "Tithe",
        ContributionCategory.CategoryType.TITHE, ContributionCategory.Currency.NGN,
        true, null, null)).getId();
  }

  @Test
  void signedChargeSuccess_movesPendingToSettled() throws Exception {
    JsonNode created = submit();
    String id = created.path("id").asText();
    String reference = created.path("gateway_reference").asText();
    String eventId = "evt-settle-" + UUID.randomUUID();

    assertEquals(200, webhook(reference, AMOUNT, "NGN", eventId, WEBHOOK_SECRET));
    JsonNode settled = waitForStatus(id, "settled");
    assertEquals(AMOUNT, settled.path("amountMinor").asLong());
    assertEquals("NGN", settled.path("currency").asText());
    PaymentReconciliation recon = awaitRecon(eventId);
    assertEquals(PaymentReconciliation.MatchResult.MATCHED, recon.getMatchResult());
    assertEquals(1, rowsWithReference(reference));
  }

  @Test
  void duplicateDelivery_settlesExactlyOnce() throws Exception {
    JsonNode created = submit();
    String id = created.path("id").asText();
    String reference = created.path("gateway_reference").asText();
    String eventId = "evt-dup-" + UUID.randomUUID();
    assertEquals(200, webhook(reference, AMOUNT, "NGN", eventId, WEBHOOK_SECRET));
    waitForStatus(id, "settled");

    assertEquals(200, webhook(reference, AMOUNT, "NGN", eventId, WEBHOOK_SECRET));
    Thread.sleep(500L);

    assertEquals("settled", read(id).path("status").asText());
    assertEquals(1, rowsWithReference(reference), "no second intent");
    assertTrue(recons.findByChurchIdAndGatewayEventId(CHURCH, eventId).isPresent(),
        "one reconciliation per gateway event");
  }

  @Test
  void forgedSignature_changesZeroRecords() throws Exception {
    JsonNode created = submit();
    String id = created.path("id").asText();
    String reference = created.path("gateway_reference").asText();
    String eventId = "evt-forged-" + UUID.randomUUID();
    long verifies = VERIFY_CALLS.get();

    assertEquals(401, webhook(reference, AMOUNT, "NGN", eventId, "wrong-secret"));
    Thread.sleep(250L);

    assertEquals("pending", read(id).path("status").asText());
    assertTrue(recons.findByChurchIdAndGatewayEventId(CHURCH, eventId).isEmpty(),
        "a forged event never reconciles");
    assertEquals(verifies, VERIFY_CALLS.get(), "a forged event never reaches verify");
  }

  @Test
  void receipt_isServedOnlyAfterSettlement() throws Exception {
    JsonNode created = submit();
    String id = created.path("id").asText();
    String reference = created.path("gateway_reference").asText();

    mvc.perform(get("/contributions/{id}/receipt", id).principal(caller()))
        .andExpect(result -> assertEquals(409, result.getResponse().getStatus(),
            "a pending contribution has no receipt"));

    assertEquals(200, webhook(reference, AMOUNT, "NGN", "evt-receipt-" + UUID.randomUUID(),
        WEBHOOK_SECRET));
    waitForStatus(id, "settled");

    MvcResult receipt = mvc.perform(get("/contributions/{id}/receipt", id)
        .principal(caller())).andReturn();
    assertEquals(200, receipt.getResponse().getStatus());
    JsonNode body = mapper.readTree(receipt.getResponse().getContentAsString());
    assertEquals("SETTLED", body.path("status").asText());
    assertFalse(body.path("shareText").asText().isBlank(), "receipt is shareable");
    assertEquals(AMOUNT, body.path("amountMinor").asLong());
  }

  @Test
  void amountMismatch_keepsPendingForReview() throws Exception {
    JsonNode created = submit();
    String id = created.path("id").asText();
    String reference = created.path("gateway_reference").asText();
    String eventId = "evt-mismatch-" + UUID.randomUUID();

    assertEquals(200, webhook(reference, AMOUNT + 1, "NGN", eventId, WEBHOOK_SECRET));

    assertEquals(PaymentReconciliation.MatchResult.MISMATCHED, awaitRecon(eventId).getMatchResult());
    assertEquals("pending", read(id).path("status").asText());
  }

  private JsonNode submit() throws Exception {
    MvcResult result = mvc.perform(post("/contributions").principal(caller())
        .header("Idempotency-Key", "settle-key-" + UUID.randomUUID())
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"category_id\":" + categoryId + ",\"amountMinor\":" + AMOUNT
            + ",\"currency\":\"NGN\"}")).andReturn();
    assertEquals(201, result.getResponse().getStatus());
    return mapper.readTree(result.getResponse().getContentAsString());
  }

  private int webhook(String reference, long amount, String currency, String eventId,
      String secret) throws Exception {
    byte[] body = ("{\"event\":\"charge.success\",\"data\":{\"id\":\"" + eventId
        + "\",\"reference\":\"" + reference + "\",\"amount\":" + amount
        + ",\"currency\":\"" + currency + "\",\"status\":\"success\"}}")
        .getBytes(StandardCharsets.UTF_8);
    Mac mac = Mac.getInstance("HmacSHA512");
    mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
    String signature = HexFormat.of().formatHex(mac.doFinal(body));
    return mvc.perform(post("/internal/webhooks/paystack")
        .contentType(MediaType.APPLICATION_JSON)
        .header("X-Paystack-Signature", signature)
        .content(body)).andReturn().getResponse().getStatus();
  }

  private JsonNode read(String id) throws Exception {
    MvcResult result = mvc.perform(get("/contributions/{id}", id).principal(caller()))
        .andReturn();
    assertEquals(200, result.getResponse().getStatus());
    return mapper.readTree(result.getResponse().getContentAsString());
  }

  private JsonNode waitForStatus(String id, String want) throws Exception {
    long deadline = System.currentTimeMillis() + 30_000L;
    while (System.currentTimeMillis() < deadline) {
      JsonNode row = read(id);
      if (want.equals(row.path("status").asText())) {
        return row;
      }
      Thread.sleep(250L);
    }
    throw new AssertionError("contribution " + id + " never reached " + want);
  }

  private PaymentReconciliation awaitRecon(String eventId) throws Exception {
    long deadline = System.currentTimeMillis() + 30_000L;
    while (System.currentTimeMillis() < deadline) {
      var found = recons.findByChurchIdAndGatewayEventId(CHURCH, eventId);
      if (found.isPresent()) {
        return found.get();
      }
      Thread.sleep(250L);
    }
    throw new AssertionError("no reconciliation for event " + eventId);
  }

  private long rowsWithReference(String reference) {
    return contributions.findByChurchId(CHURCH).stream()
        .filter(row -> reference.equals(row.getGatewayReference())).count();
  }

  private static TestingAuthenticationToken caller() {
    TestingAuthenticationToken token = new TestingAuthenticationToken(
        "member-" + MEMBER, null, "ROLE_MEMBER_" + CHURCH);
    token.setAuthenticated(true);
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
