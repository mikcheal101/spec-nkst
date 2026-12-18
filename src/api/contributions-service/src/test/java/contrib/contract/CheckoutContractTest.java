package contrib.contract;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isIn;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import contrib.domain.ContributionCategory;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import contrib.repository.PaymentReconciliationRepository;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Set;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

/** US1 checkout contract: submit/discovery/settle-once webhook over the openapi surface. Real DB, signed webhooks, async settle polling. */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CheckoutContractTest {

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contributions_checkout_contract")
      .withUsername("root")
      .withPassword("test");

  @Container
  @ServiceConnection
  static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka-native:3.8.0");

  static final String WEBHOOK_SECRET = "whsec_contract_test_only";

  static HttpServer paystackStub;

  @DynamicPropertySource
  static void gatewayProps(DynamicPropertyRegistry registry) throws Exception {
    paystackStub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    paystackStub.createContext("/transaction/initialize", exchange -> {
      String json = "{\"status\":true,\"data\":{\"authorization_url\":"
          + "\"https://checkout.paystack.test/pay/abc\",\"reference\":\"c-test-ref\"}}";
      byte[] out = json.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().add("Content-Type", "application/json");
      exchange.sendResponseHeaders(200, out.length);
      try (OutputStream body = exchange.getResponseBody()) {
        body.write(out);
      }
    });
    paystackStub.createContext("/transaction/verify", exchange -> {
      String path = exchange.getRequestURI().getPath();
      String reference = path.substring(path.lastIndexOf('/') + 1);
      String json = "{\"status\":true,\"data\":{\"status\":\"success\",\"reference\":\"" + reference
          + "\",\"amount\":5000,\"currency\":\"NGN\"}}";
      byte[] out = json.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().add("Content-Type", "application/json");
      exchange.sendResponseHeaders(200, out.length);
      try (OutputStream body = exchange.getResponseBody()) {
        body.write(out);
      }
    });
    paystackStub.start();
    String base = "http://127.0.0.1:" + paystackStub.getAddress().getPort();
    registry.add("paystack.base-url", () -> base);
    registry.add("paystack.webhook-secret", () -> WEBHOOK_SECRET);
    registry.add("paystack.secret-key", () -> "sk_test_only");
  }

  @AfterAll
  static void stopStub() {
    if (paystackStub != null) {
      paystackStub.stop(0);
    }
  }

  private static final Set<String> STATUSES = Set.of("pending", "settled", "reversed", "failed");
  private static final Set<String> CURRENCIES = Set.of("NGN", "USD");
  private static final Set<String> CATEGORY_TYPES = Set.of("tithe", "offering", "custom-other");

  private static final String MEMBER_TOKEN = "Bearer test-member-token";

  private long titheId;
  private long usdTitheId;
  private long otherChurchId;
  private long inactiveId;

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

  @BeforeAll
  void seed() {
    titheId = categories.save(new ContributionCategory(1L, "Tithe",
        ContributionCategory.CategoryType.TITHE, ContributionCategory.Currency.NGN,
        true, null, null)).getId();
    usdTitheId = categories.save(new ContributionCategory(1L, "Tithe USD",
        ContributionCategory.CategoryType.TITHE, ContributionCategory.Currency.USD,
        true, null, null)).getId();
    otherChurchId = categories.save(new ContributionCategory(2L, "Offering",
        ContributionCategory.CategoryType.OFFERING, ContributionCategory.Currency.NGN,
        true, null, null)).getId();
    inactiveId = categories.save(new ContributionCategory(1L, "Old Drive",
        ContributionCategory.CategoryType.OFFERING, ContributionCategory.Currency.NGN,
        false, null, null)).getId();
  }

  @Test
  void submitValidNgn_returnsPendingContribution() throws Exception {
    mvc.perform(post("/contributions")
        .headers(auth())
        .header("Idempotency-Key", "key-ngn-001")
        .contentType(MediaType.APPLICATION_JSON)
        .content(submit(1L, titheId, 5000, "NGN")))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.status").value("pending"))
        .andExpect(jsonPath("$.amountMinor").value(5000))
        .andExpect(jsonPath("$.currency").value("NGN"))
        .andExpect(jsonPath("$.category_id").value(String.valueOf(titheId)));
  }

  @Test
  void submitValidUsd_idempotentKeyReturnsFirstRecord() throws Exception {
    String body = submit(1L, usdTitheId, 200, "USD");
    String first = postContribution(body, "key-usd-001", 201).path("id").asText();
    MvcResult repeat = mvc.perform(post("/contributions").headers(auth())
            .header("Idempotency-Key", "key-usd-001").contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isOk())
        .andReturn();
    String second = mapper.readTree(repeat.getResponse().getContentAsString()).path("id").asText();
    assert first.equals(second) : "idempotency key must return the first record";
  }

  @Test
  void submitGbpMismatchedWithCategory_rejectedWith422() throws Exception {
    // GBP is a supported currency now; the tithe category is NGN, so the
    // mismatch is a validation failure rather than an unsupported currency.
    postContribution(submit(1L, titheId, 5000, "GBP"), "key-gbp-001", 422);
  }

  @Test
  void submitUnknownCurrency_rejectedWith400() throws Exception {
    postContribution(submit(1L, titheId, 5000, "EUR"), "key-eur-001", 400);
  }

  @Test
  void submitInactiveCategory_rejectedWith422() throws Exception {
    postContribution(submit(1L, inactiveId, 5000, "NGN"), "key-inactive-001", 422);
  }

  @Test
  void discovery_listsOnlyActiveOwnChurchCategories() throws Exception {
    mvc.perform(get("/contributions/categories").headers(auth())).andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[*].active", everyItem(is(true))))
        .andExpect(jsonPath("$[*].currency", everyItem(isIn(CURRENCIES))))
        .andExpect(jsonPath("$[*].type", everyItem(isIn(CATEGORY_TYPES))));
  }

  @Test
  void webhookValidSignature_settlesAndIgnoresDuplicate() throws Exception {
    JsonNode created = postContribution(submit(1L, titheId, 5000, "NGN"), "key-wh-001", 201);
    String id = created.path("id").asText();
    String reference = created.path("gateway_reference").asText();
    String eventId = "evt-" + reference;
    sendWebhook(reference, 5000, "NGN", true, 200);
    JsonNode receipt = waitForSettled(id, eventId);
    assert "settled".equals(receipt.path("status").asText());
    assert receipt.path("amountMinor").asInt() == 5000;
    assert "NGN".equals(receipt.path("currency").asText());
    assert String.valueOf(titheId).equals(receipt.path("category_id").asText());
    assert reference.equals(receipt.path("gateway_reference").asText());
    sendWebhook(reference, 5000, "NGN", true, 200);
    assert "settled".equals(waitForSettled(id, eventId).path("status").asText());
    assert 1L == contributions.findByChurchId(1L).stream()
        .filter(row -> reference.equals(row.getGatewayReference())).count();
    assert recons.findByChurchIdAndGatewayEventId(1L, eventId).isPresent();
    assert "MATCHED".equals(recons.findByChurchIdAndGatewayEventId(1L, eventId)
        .orElseThrow().getMatchResult().name());
    assert 1L == recons.findForReview(1L, null, null, null).stream()
        .filter(row -> eventId.equals(row.getGatewayEventId())).count();
  }

  @Test
  void webhookInvalidSignature_causesNoStateChange() throws Exception {
    String id = postContribution(submit(1L, titheId, 5000, "NGN"), "key-wh-bad-001", 201)
        .path("id").asText();
    mvc.perform(post("/internal/webhooks/paystack")
            .header("X-Paystack-Signature", sign("{}", "wrong-secret"))
            .contentType(MediaType.APPLICATION_JSON)
            .content(webhook("ref-wh-bad-001", 5000, "NGN")))
        .andExpect(status().isUnauthorized());
    mvc.perform(get("/contributions/" + id).headers(auth()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status", not("settled")));
  }

  @Test
  void contributionShape_usesCanonicalCodes() throws Exception {
    JsonNode body = postContribution(submit(1L, titheId, 5000, "NGN"), "key-shape-001", 201);
    assert STATUSES.contains(body.path("status").asText()) : "unknown status";
    assert !"verified-settled".equals(body.path("status").asText()) : "legacy status code";
    assert body.path("amountMinor").isIntegralNumber() : "amountMinor must be integer minor units";
    assert CURRENCIES.contains(body.path("currency").asText()) : "currency must be NGN or USD";
  }

  private JsonNode postContribution(String body, String key, int expected) throws Exception {
    MvcResult result = mvc.perform(post("/contributions").headers(auth())
            .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().is(expected)).andReturn();
    return mapper.readTree(result.getResponse().getContentAsString());
  }
  private void sendWebhook(String ref, int amount, String currency, boolean valid, int expected)
      throws Exception {
    String body = webhook(ref, amount, currency);
    String signature = valid ? sign(body, WEBHOOK_SECRET) : sign(body, "wrong-secret");
    mvc.perform(post("/internal/webhooks/paystack")
            .header("X-Paystack-Signature", signature)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().is(expected));
  }
  private JsonNode waitForSettled(String id, String eventId) throws Exception {
    for (int i = 0; i < 40; i++) {
      MvcResult result = mvc.perform(get("/contributions/" + id).headers(auth()))
          .andExpect(status().isOk())
          .andReturn();
      JsonNode receipt = mapper.readTree(result.getResponse().getContentAsString());
      boolean reconReady = recons.findByChurchIdAndGatewayEventId(1L, eventId).isPresent();
      if ("settled".equals(receipt.path("status").asText()) && reconReady) {
        return receipt;
      }
      Thread.sleep(250);
    }
    throw new AssertionError("contribution " + id + " never settled");
  }
  private static String sign(String body, String secret) throws Exception {
    Mac mac = Mac.getInstance("HmacSHA512");
    mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
    return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
  }
  private org.springframework.http.HttpHeaders auth() {
    org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
    headers.set("Authorization", MEMBER_TOKEN);
    return headers;
  }
  private String submit(long church, long category, int amountMinor, String currency) {
    return "{\"church_id\":" + church + ",\"category_id\":" + category
        + ",\"amountMinor\":" + amountMinor + ",\"currency\":\"" + currency + "\"}";
  }
  private String webhook(String ref, int amount, String currency) {
    return "{\"event\":\"charge.success\",\"data\":{\"id\":\"evt-" + ref + "\",\"reference\":\"" + ref
        + "\",\"amount\":" + amount + ",\"currency\":\"" + currency + "\",\"status\":\"success\"}}";
  }
}
