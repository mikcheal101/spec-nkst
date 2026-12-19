package contrib.integration;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.domain.ContributionChannel;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import contrib.service.VirtualAccountService;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

// Bank-transfer replay after an issuance-store loss (restart or scale-out).
// A recorded issuance always replays; a lost NGN issuance re-issues; a legacy
// non-NGN intent reports a precise 409 instead of re-applying the NGN-only
// new-submission policy as a 422.
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Testcontainers
class BankTransferReplayStoreLossTest {

  static final long CHURCH = 53L;
  static final long MEMBER = 707L;
  static final long AMOUNT = 500_000L;

  static HttpServer gatewayStub;

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contributions_bank_replay_loss")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @Container
  @ServiceConnection
  static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka-native:3.8.0");

  @DynamicPropertySource
  static void gatewayProps(DynamicPropertyRegistry registry) throws Exception {
    gatewayStub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    gatewayStub.createContext("/dedicated_account/assign",
        BankTransferReplayStoreLossTest::assign);
    gatewayStub.start();
    String base = "http://127.0.0.1:" + gatewayStub.getAddress().getPort();
    registry.add("paystack.base-url", () -> base);
    registry.add("paystack.webhook-secret", () -> "whsec_replay_loss_test_only");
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
  VirtualAccountService.IssuanceStore issuanceStore;

  @Test
  void ngnReplayAfterStoreLossReissuesTheAccount() throws Exception {
    ContributionCategory category = category("Offering", ContributionCategory.Currency.NGN);
    String key = "key-" + UUID.randomUUID();
    JsonNode issued = initiate(key, AMOUNT, "NGN", category.getId(), 201);
    String reference = issued.path("account").path("reference").asText();
    String id = issued.path("id").asText();
    assertTrue(issuanceStore.find(reference).isPresent());

    issuanceStore.remove(reference);

    JsonNode replay = initiate(key, AMOUNT, "NGN", category.getId(), 200);
    assertEquals(id, replay.path("id").asText());
    assertEquals(reference, replay.path("account").path("reference").asText());
    assertFalse(replay.path("account").path("accountNumber").asText().isBlank());
  }

  @Test
  void legacyNonNgnReplayAfterStoreLossReportsUnavailableNot422() throws Exception {
    ContributionCategory category = category("Mission USD", ContributionCategory.Currency.USD);
    String key = "key-" + UUID.randomUUID();
    String reference = "c-" + UUID.randomUUID().toString().replace("-", "");
    Contribution legacy = contributions.save(new Contribution(CHURCH, category.getId(), MEMBER,
        AMOUNT, Contribution.Currency.USD, key, reference,
        ContributionChannel.DEDICATED_VIRTUAL_ACCOUNT));
    assertTrue(issuanceStore.find(reference).isEmpty());

    MvcResult result = initiateRaw(key, AMOUNT, "USD", category.getId());

    assertEquals(409, result.getResponse().getStatus());
    JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
    assertEquals("VIRTUAL_ACCOUNT_UNAVAILABLE", body.path("code").asText());
    assertEquals(Contribution.Status.PENDING, contributions
        .findByChurchIdAndId(CHURCH, legacy.getId()).orElseThrow().getStatus());
  }

  @Test
  void legacyNonNgnReplayWithRecordedIssuanceReturnsIt() throws Exception {
    ContributionCategory category = category("Mission USD", ContributionCategory.Currency.USD);
    String key = "key-" + UUID.randomUUID();
    String reference = "c-" + UUID.randomUUID().toString().replace("-", "");
    contributions.save(new Contribution(CHURCH, category.getId(), MEMBER, AMOUNT,
        Contribution.Currency.USD, key, reference, ContributionChannel.DEDICATED_VIRTUAL_ACCOUNT));
    issuanceStore.claim(reference, () -> new VirtualAccountService.Issuance(
        new VirtualAccountService.VirtualAccount("0123456789", "Legacy Bank",
            AMOUNT, "USD", reference, 11L),
        Instant.now().plusSeconds(60)));

    JsonNode replay = initiate(key, AMOUNT, "USD", category.getId(), 200);

    assertEquals("0123456789", replay.path("account").path("accountNumber").asText());
    assertEquals("USD", replay.path("account").path("currency").asText());
  }

  ContributionCategory category(String name, ContributionCategory.Currency currency) {
    return categories.save(new ContributionCategory(CHURCH, name,
        ContributionCategory.CategoryType.OFFERING, currency, true, null, null));
  }

  JsonNode initiate(String key, long amount, String currency, long categoryId, int expected)
      throws Exception {
    MvcResult result = initiateRaw(key, amount, currency, categoryId);
    assertEquals(expected, result.getResponse().getStatus());
    return mapper.readTree(result.getResponse().getContentAsString());
  }

  MvcResult initiateRaw(String key, long amount, String currency, long categoryId)
      throws Exception {
    String json = "{\"church_id\":%d,\"category_id\":%d,\"member_id\":%d,"
        .formatted(CHURCH, categoryId, MEMBER)
        + "\"amountMinor\":%d,\"currency\":\"%s\"}".formatted(amount, currency);
    return mvc.perform(post("/contributions/bank-transfer/initiate")
        .principal(memberCaller())
        .contentType(MediaType.APPLICATION_JSON)
        .header("Idempotency-Key", key)
        .content(json)).andReturn();
  }

  static TestingAuthenticationToken memberCaller() {
    TestingAuthenticationToken token = new TestingAuthenticationToken(
        "member-" + MEMBER, null, "ROLE_MEMBER_" + CHURCH);
    token.setAuthenticated(true);
    return token;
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
