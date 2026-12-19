package contrib.contract;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.HttpServer;
import contrib.domain.ContributionCategory;
import contrib.repository.ContributionAuditEventRepository;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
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
 * Exact submit-denial splits for US1 checkout (companion to CheckoutContractTest).
 *
 * <p>A member submitting against another church's category is denied closed:
 * 403 with the coded {@code SCOPE_DENIED} body, zero contribution rows, zero
 * audit rows, an unused idempotency key, an untouched victim category, and no
 * leaked category name or id in the denial body.
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CheckoutSubmitDenialContractTest {

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contributions_checkout_denial")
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
      String json = "{\"status\":true,\"data\":{\"authorization_url\":"
          + "\"https://checkout.paystack.test/pay/deny\",\"reference\":\"c-deny-ref\"}}";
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
    registry.add("paystack.secret-key", () -> "sk_test_only");
  }

  @AfterAll
  static void stopStub() {
    if (paystackStub != null) {
      paystackStub.stop(0);
    }
  }

  private static final String MEMBER_TOKEN = "Bearer test-member-token";

  private long foreignCategoryId;

  @Autowired
  private MockMvc mvc;

  @Autowired
  private ObjectMapper mapper;

  @Autowired
  private ContributionCategoryRepository categories;

  @Autowired
  private ContributionRepository contributions;

  @Autowired
  private ContributionAuditEventRepository audits;

  @BeforeAll
  void seed() {
    categories.save(new ContributionCategory(1L, "Tithe",
        ContributionCategory.CategoryType.TITHE, ContributionCategory.Currency.NGN,
        true, null, null));
    foreignCategoryId = categories.save(new ContributionCategory(2L, "Victim Offering",
        ContributionCategory.CategoryType.OFFERING, ContributionCategory.Currency.NGN,
        true, null, null)).getId();
  }

  @Test
  void submitCrossChurchCategory_deniedScopeDeniedWithZeroSideEffects() throws Exception {
    String key = "key-cross-deny-001";
    MvcResult result = mvc.perform(post("/contributions")
            .headers(auth())
            .header("Idempotency-Key", key)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"church_id\":1,\"category_id\":" + foreignCategoryId
                + ",\"amountMinor\":5000,\"currency\":\"NGN\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_DENIED"))
        .andExpect(jsonPath("$.message").exists())
        .andExpect(jsonPath("$.correlationId").exists())
        .andExpect(jsonPath("$.id").doesNotExist())
        .andReturn();
    String body = result.getResponse().getContentAsString();
    JsonNode denial = mapper.readTree(body);
    assert "SCOPE_DENIED".equals(denial.path("code").asText());
    assert !denial.path("correlationId").asText().isBlank();
    assert !body.contains("Victim Offering") : "denial leaks the foreign category name";
    assertFalse(body.contains("\"id\"") || body.contains("\"category_id\""),
        "denial leaks an id field");
    assert contributions.findByChurchId(1L).isEmpty() : "denial wrote a contribution row";
    assert contributions.findByChurchIdAndMemberIdAndIdempotencyKey(1L, 1L, key).isEmpty()
        : "denial consumed the idempotency key";
    assert audits.findByChurchIdOrderByOccurredAtAsc(1L).isEmpty() : "denial wrote audit";
    assert audits.findByChurchIdOrderByOccurredAtAsc(2L).isEmpty() : "denial touched victim audits";
    assert categories.findByChurchIdAndId(2L, foreignCategoryId).orElseThrow().isActive()
        : "denial changed the victim category";
  }

  private static HttpHeaders auth() {
    HttpHeaders headers = new HttpHeaders();
    headers.set("Authorization", MEMBER_TOKEN);
    return headers;
  }
}
