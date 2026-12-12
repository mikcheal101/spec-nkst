package contrib.contract;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isIn;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import contrib.domain.ContributionAuditEvent;
import contrib.domain.ContributionCategory;
import contrib.repository.ContributionAuditEventRepository;
import contrib.repository.ContributionCategoryRepository;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** US2 category admin contract: create/list/activate/deactivate, 403 without the admin role, one audit event per change, canonical {@code custom-other}. */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Testcontainers
class CategoryContractTest {

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contributions_category_contract")
      .withUsername("root")
      .withPassword("test");

  private static final Set<String> TYPES = Set.of("tithe", "offering", "custom-other");
  private static final Set<String> CURRENCIES = Set.of("NGN", "USD");

  private static final String ADMIN_TOKEN = "Bearer test-admin-token";
  private static final String SUPERADMIN_TOKEN = "Bearer test-super-admin-token";
  private static final String MEMBER_TOKEN = "Bearer test-member-token";

  @Autowired
  private MockMvc mvc;

  @MockitoBean
  private ContributionCategoryRepository categories;

  @MockitoBean
  private ContributionAuditEventRepository audits;

  @BeforeEach
  void stubSaveEcho() throws Exception {
    when(categories.save(any(ContributionCategory.class))).thenAnswer(invocation -> {
      ContributionCategory category = invocation.getArgument(0);
      if (category.getId() == null) {
        var id = ContributionCategory.class.getDeclaredField("id");
        id.setAccessible(true);
        id.set(category, 7L);
      }
      return category;
    });
    when(audits.save(any(ContributionAuditEvent.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void createAsChurchAdmin_returns201WithCanonicalType() throws Exception {
    MvcResult result = mvc.perform(post("/admin/categories")
            .headers(headers(ADMIN_TOKEN))
            .contentType(MediaType.APPLICATION_JSON)
            .content(categoryJson("Harvest Giving", "custom-other", "NGN", null)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.name").value("Harvest Giving"))
        .andExpect(jsonPath("$.type").value("custom-other"))
        .andExpect(jsonPath("$.currency").value("NGN"))
        .andExpect(jsonPath("$.active").value(false))
        .andReturn();
    assertNoSecrets(result);
    assertAuditShape(captureAudit());
  }

  @Test
  void createAsSuperAdmin_returns201() throws Exception {
    MvcResult result = mvc.perform(post("/admin/categories")
            .headers(headers(SUPERADMIN_TOKEN))
            .contentType(MediaType.APPLICATION_JSON)
            .content(categoryJson("Offering", "offering", "USD", null)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.type").value("offering"))
        .andExpect(jsonPath("$.currency").value("USD"))
        .andReturn();
    assertNoSecrets(result);
    assertAuditShape(captureAudit());
  }

  @Test
  void listAsChurchAdmin_returnsScopedCategoriesWithCanonicalCodes() throws Exception {
    when(categories.findByChurchId(any())).thenReturn(List.of(
        stored(7L, 1L, true), stored(8L, 1L, false)));
    when(categories.findByChurchIdAndActive(any(), anyBoolean())).thenAnswer(invocation ->
        invocation.getArgument(1).equals(Boolean.TRUE)
            ? List.of(stored(7L, 1L, true)) : List.of(stored(8L, 1L, false)));
    MvcResult result = mvc.perform(get("/admin/categories").headers(headers(ADMIN_TOKEN)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isArray())
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[*].type", everyItem(isIn(TYPES))))
        .andExpect(jsonPath("$[*].currency", everyItem(isIn(CURRENCIES))))
        .andExpect(jsonPath("$.role").doesNotExist())
        .andExpect(jsonPath("$.roles").doesNotExist())
        .andExpect(jsonPath("$.permissions").doesNotExist())
        .andReturn();
    assertNoSecrets(result);
  }

  @Test
  void activateViaPut_returns200WithCanonicalType() throws Exception {
    when(categories.findByChurchIdAndId(any(), any()))
        .thenReturn(Optional.of(stored(7L, 1L, false)));
    when(categories.findById(any())).thenReturn(Optional.of(stored(7L, 1L, false)));
    MvcResult result = mvc.perform(put("/admin/categories/7")
            .headers(headers(ADMIN_TOKEN))
            .contentType(MediaType.APPLICATION_JSON)
            .content(categoryJson("Harvest Giving", "custom-other", "NGN", true)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("Harvest Giving"))
        .andExpect(jsonPath("$.type").value("custom-other"))
        .andExpect(jsonPath("$.active").value(true))
        .andReturn();
    assertNoSecrets(result);
    assertAuditShape(captureAudit());
  }

  @Test
  void deactivateViaDelete_returns200AndEmitsAudit() throws Exception {
    when(categories.findByChurchIdAndId(any(), any()))
        .thenReturn(Optional.of(stored(7L, 1L, true)));
    when(categories.findById(any())).thenReturn(Optional.of(stored(7L, 1L, true)));
    MvcResult result = mvc.perform(delete("/admin/categories/7")
            .headers(headers(ADMIN_TOKEN)))
        .andExpect(status().isOk())
        .andReturn();
    assertNoSecrets(result);
    assertAuditShape(captureAudit());
  }

  @Test
  void createAsMember_denied403WithErrorShapeAndNoSideEffects() throws Exception {
    mvc.perform(post("/admin/categories")
            .headers(headers(MEMBER_TOKEN))
            .contentType(MediaType.APPLICATION_JSON)
            .content(categoryJson("Harvest Giving", "custom-other", "NGN", null)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").exists())
        .andExpect(jsonPath("$.message").exists())
        .andExpect(jsonPath("$.correlationId").exists());
    verify(audits, never()).save(any(ContributionAuditEvent.class));
  }

  @Test
  void listAsMember_denied403() throws Exception {
    mvc.perform(get("/admin/categories").headers(headers(MEMBER_TOKEN)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").exists())
        .andExpect(jsonPath("$.correlationId").exists());
  }

  @Test
  void crossChurchAdminWrite_deniedWithoutDisclosure() throws Exception {
    int code = mvc.perform(put("/admin/categories/9")
            .headers(headers(ADMIN_TOKEN))
            .contentType(MediaType.APPLICATION_JSON)
            .content(categoryJson("Foreign Fund", "tithe", "NGN", true)))
        .andReturn().getResponse().getStatus();
    assertTrue(code == 403 || code == 404, "expected 403 or 404, got " + code);
    verify(audits, never()).save(any(ContributionAuditEvent.class));
  }

  @Test
  void createWithoutIdentity_denied401() throws Exception {
    mvc.perform(post("/admin/categories")
            .contentType(MediaType.APPLICATION_JSON)
            .content(categoryJson("Harvest Giving", "custom-other", "NGN", null)))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").exists())
        .andExpect(jsonPath("$.correlationId").exists());
  }

  @Test
  void createWithUnknownType_rejected400() throws Exception {
    mvc.perform(post("/admin/categories")
            .headers(headers(ADMIN_TOKEN))
            .contentType(MediaType.APPLICATION_JSON)
            .content(categoryJson("Harvest Giving", "weekly-special", "NGN", null)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").exists())
        .andExpect(jsonPath("$.correlationId").exists());
  }

  @Test
  void createWithGbpCurrency_rejected400() throws Exception {
    mvc.perform(post("/admin/categories")
            .headers(headers(ADMIN_TOKEN))
            .contentType(MediaType.APPLICATION_JSON)
            .content(categoryJson("Harvest Giving", "custom-other", "GBP", null)))
        .andExpect(status().isBadRequest());
  }

  private ContributionAuditEvent captureAudit() {
    ArgumentCaptor<ContributionAuditEvent> captor =
        ArgumentCaptor.forClass(ContributionAuditEvent.class);
    verify(audits, atLeastOnce()).save(captor.capture());
    return captor.getValue();
  }

  private static void assertAuditShape(ContributionAuditEvent event) {
    assertEquals(ContributionAuditEvent.EntityType.CATEGORY, event.getEntityType());
    assertTrue(event.getChurchId() != null, "audit carries church scope");
    assertFalse(blank(event.getActorId()), "audit carries actor");
    assertFalse(blank(event.getAction()), "audit carries action");
    assertFalse(blank(event.getReasonCode()), "audit carries reason code");
    assertTrue(event.getOccurredAt() != null, "audit carries timestamp");
    for (var method : event.getClass().getMethods()) {
      String name = method.getName().toLowerCase();
      assertFalse(name.contains("secret") || name.contains("password")
          || name.contains("apikey") || name.contains("signature")
          || name.contains("credential") || name.contains("privatekey"),
          "audit exposes secret accessor " + method.getName());
    }
  }

  private static void assertNoSecrets(MvcResult result) throws Exception {
    String body = result.getResponse().getContentAsString().toLowerCase();
    assertFalse(body.contains("secret"), "response leaks secret");
    assertFalse(body.contains("password"), "response leaks password");
    assertFalse(body.contains("apikey") || body.contains("api_key"), "response leaks api key");
    assertFalse(body.contains("privatekey"), "response leaks private key");
  }

  private static boolean blank(String value) {
    return value == null || value.isBlank();
  }

  private static ContributionCategory stored(long id, long church, boolean active)
      throws Exception {
    ContributionCategory category = new ContributionCategory(church, "Harvest Giving",
        ContributionCategory.CategoryType.CUSTOM_OTHER, ContributionCategory.Currency.NGN,
        active, 100L, 100_000L);
    var field = ContributionCategory.class.getDeclaredField("id");
    field.setAccessible(true);
    field.set(category, id);
    return category;
  }

  private static HttpHeaders headers(String token) {
    HttpHeaders headers = new HttpHeaders();
    headers.set("Authorization", token);
    headers.set("X-Ssl-Client-Verified", "SUCCESS");
    headers.set("X-Ssl-Client-CN", "web-test-client");
    return headers;
  }

  private static String categoryJson(String name, String type, String currency, Boolean active) {
    String body = "{\"name\":\"" + name + "\",\"type\":\"" + type
        + "\",\"currency\":\"" + currency + "\"";
    return active == null ? body + "}" : body + ",\"active\":" + active + "}";
  }
}
