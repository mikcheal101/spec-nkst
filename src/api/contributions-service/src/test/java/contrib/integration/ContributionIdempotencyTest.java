package contrib.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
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
import org.springframework.jdbc.core.JdbcTemplate;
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
 * T045 [US2] contribution idempotency (FR-022, SC-004).
 *
 * <p>Double-tap and retry return the first intent and call the gateway once.
 * The key survives settlement and failure, and is unique per member
 * (research.md D8). A pending key never expires by age alone: retirement is
 * final state plus 24 hours, and that cleanup has no clock seam yet, so the
 * boundary itself stays a recorded gap while "no early expiry" is proven.
 *
 * <p>Red-first: the same key from a second member conflicts today because
 * the claim is scoped per church, not per member.
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ContributionIdempotencyTest {

  static final long CHURCH = 21L;
  static final long FIRST = 911L;
  static final long SECOND = 912L;
  static final long AMOUNT = 25_000L;
  static final AtomicLong GATEWAY_CALLS = new AtomicLong();

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contributions_idempotency")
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
    paystackStub.start();
    String base = "http://127.0.0.1:" + paystackStub.getAddress().getPort();
    registry.add("paystack.base-url", () -> base);
    registry.add("paystack.secret-key", () -> "sk_test_only");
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
  private JdbcTemplate jdbc;

  private long categoryId;

  @BeforeAll
  void seed() {
    categoryId = categories.save(new ContributionCategory(CHURCH, "Tithe",
        ContributionCategory.CategoryType.TITHE, ContributionCategory.Currency.NGN,
        true, null, null)).getId();
  }

  @Test
  void doubleTap_sameKey_createsOneIntentAndOneGatewayCall() throws Exception {
    String key = "tap-" + UUID.randomUUID();
    long calls = GATEWAY_CALLS.get();

    JsonNode first = submit(FIRST, AMOUNT, key, null, 201);
    JsonNode second = submit(FIRST, AMOUNT, key, null, 200);

    assertEquals(first.path("id").asText(), second.path("id").asText());
    assertEquals(1, rowsWithKey(key), "one payment intent per key");
    assertEquals(calls + 1, GATEWAY_CALLS.get(), "the gateway initializes once");
  }

  @Test
  void retry_withNewCorrelationId_returnsOriginal() throws Exception {
    String key = "retry-" + UUID.randomUUID();

    JsonNode first = submit(FIRST, AMOUNT, key, "corr-1", 201);
    JsonNode retry = submit(FIRST, AMOUNT, key, "corr-2", 200);

    assertEquals(first.path("id").asText(), retry.path("id").asText());
    assertEquals(1, rowsWithKey(key));
  }

  @Test
  void retryAfterSettlement_returnsSettledOriginal() throws Exception {
    String key = "settled-" + UUID.randomUUID();
    String id = submit(FIRST, AMOUNT, key, null, 201).path("id").asText();
    transitionTo(id, Contribution.Status.SETTLED);

    JsonNode replay = submit(FIRST, AMOUNT, key, null, 200);

    assertEquals(id, replay.path("id").asText());
    assertEquals("settled", replay.path("status").asText());
    assertEquals(1, rowsWithKey(key), "a final-state key is retained, not reissued");
  }

  @Test
  void retryAfterFailure_returnsFailedOriginal() throws Exception {
    String key = "failed-" + UUID.randomUUID();
    String id = submit(FIRST, AMOUNT, key, null, 201).path("id").asText();
    transitionTo(id, Contribution.Status.FAILED);

    JsonNode replay = submit(FIRST, AMOUNT, key, null, 200);

    assertEquals(id, replay.path("id").asText());
    assertEquals("failed", replay.path("status").asText());
    assertEquals(1, rowsWithKey(key));
  }

  @Test
  void sameKey_forDifferentMember_createsSeparateIntent() throws Exception {
    String key = "member-scoped-" + UUID.randomUUID();

    JsonNode first = submit(FIRST, AMOUNT, key, null, 201);
    JsonNode second = submit(SECOND, AMOUNT, key, null, 201);

    assertNotEquals(first.path("id").asText(), second.path("id").asText(),
        "research.md D8 makes the key unique per member, not per church");
    assertEquals(2, rowsWithKey(key));
  }

  @Test
  void sameKey_differentAmount_conflicts() throws Exception {
    String key = "conflict-" + UUID.randomUUID();
    submit(FIRST, AMOUNT, key, null, 201);

    submit(FIRST, AMOUNT + 1, key, null, 409);
    assertEquals(1, rowsWithKey(key));
  }

  @Test
  void pendingKey_isNotExpiredByAge() throws Exception {
    String key = "aged-" + UUID.randomUUID();
    String id = submit(FIRST, AMOUNT, key, null, 201).path("id").asText();
    jdbc.update("UPDATE contribution SET created_at = ? WHERE id = ?",
        Timestamp.from(Instant.now().minus(Duration.ofHours(25))), Long.parseLong(id));

    JsonNode replay = submit(FIRST, AMOUNT, key, null, 200);

    assertEquals(id, replay.path("id").asText(),
        "a pending intent keeps its key regardless of age");
  }

  private JsonNode submit(long memberId, long amount, String key, String correlation,
      int expected) throws Exception {
    var request = post("/contributions")
        .principal(caller(memberId))
        .header("Idempotency-Key", key)
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"category_id\":" + categoryId + ",\"amountMinor\":" + amount
            + ",\"currency\":\"NGN\"}");
    if (correlation != null) {
      request = request.header("X-Correlation-Id", correlation);
    }
    MvcResult result = mvc.perform(request).andReturn();
    assertEquals(expected, result.getResponse().getStatus());
    return mapper.readTree(result.getResponse().getContentAsString());
  }

  private void transitionTo(String id, Contribution.Status status) {
    Contribution row = contributions.findByChurchIdAndId(CHURCH, Long.parseLong(id))
        .orElseThrow();
    row.transitionTo(status);
    contributions.save(row);
  }

  private long rowsWithKey(String key) {
    return contributions.findByChurchId(CHURCH).stream()
        .filter(row -> key.equals(row.getIdempotencyKey())).count();
  }

  private static TestingAuthenticationToken caller(long memberId) {
    TestingAuthenticationToken token = new TestingAuthenticationToken(
        "member-" + memberId, null, "ROLE_MEMBER_" + CHURCH);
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
