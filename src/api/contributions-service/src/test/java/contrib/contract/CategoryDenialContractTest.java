package contrib.contract;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import contrib.domain.ContributionAuditEvent;
import contrib.domain.ContributionCategory;
import contrib.repository.ContributionAuditEventRepository;
import contrib.repository.ContributionCategoryRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Exact denial splits for US2 category admin (companion to CategoryContractTest).
 *
 * <p>A church admin writing a category that exists in another church is denied
 * closed with 403, zero audit rows, zero category writes, and no leaked name
 * or id. Writing an id that exists nowhere returns 404 with the same zero
 * side effects. Foreign existence is proven with the scoped
 * {@code findByChurchId} finder only: unscoped finders no longer exist.
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Testcontainers
class CategoryDenialContractTest {

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contributions_category_denial")
      .withUsername("root")
      .withPassword("test");

  private static final String ADMIN_TOKEN = "Bearer test-admin-token";

  @Autowired
  private MockMvc mvc;

  @MockitoBean
  private ContributionCategoryRepository categories;

  @MockitoBean
  private ContributionAuditEventRepository audits;

  @BeforeEach
  void stubSaveEcho() {
    when(categories.save(any(ContributionCategory.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(audits.save(any(ContributionAuditEvent.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void foreignAdminWriteExistingId_denied403WithoutDisclosure() throws Exception {
    when(categories.findByChurchIdAndId(1L, 9L)).thenReturn(Optional.empty());
    when(categories.existsById(9L)).thenReturn(true);
    when(categories.findByChurchId(2L)).thenReturn(List.of(stored(9L, 2L, true)));

    MvcResult result = mvc.perform(put("/admin/categories/9")
            .headers(headers(ADMIN_TOKEN))
            .contentType(MediaType.APPLICATION_JSON)
            .content(categoryJson("Foreign Fund", "tithe", "NGN", true)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"))
        .andExpect(jsonPath("$.message").exists())
        .andExpect(jsonPath("$.correlationId").exists())
        .andExpect(jsonPath("$.id").doesNotExist())
        .andReturn();
    String body = result.getResponse().getContentAsString();
    assertFalse(body.contains("Foreign Fund"), "denial leaks the foreign category name");
    verify(audits, never()).save(any(ContributionAuditEvent.class));
    verify(categories, never()).save(any(ContributionCategory.class));
  }

  @Test
  void missingCategoryWrite_returns404WithZeroSideEffects() throws Exception {
    when(categories.findByChurchIdAndId(1L, 908L)).thenReturn(Optional.empty());
    when(categories.existsById(908L)).thenReturn(false);

    MvcResult result = mvc.perform(put("/admin/categories/908")
            .headers(headers(ADMIN_TOKEN))
            .contentType(MediaType.APPLICATION_JSON)
            .content(categoryJson("Ghost Fund", "tithe", "NGN", true)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").exists())
        .andExpect(jsonPath("$.message").exists())
        .andExpect(jsonPath("$.correlationId").exists())
        .andExpect(jsonPath("$.id").doesNotExist())
        .andReturn();
    String body = result.getResponse().getContentAsString();
    assertFalse(body.contains("Ghost Fund"), "denial leaks the requested name");
    assertFalse(body.contains("\"id\""), "denial leaks an id field");
    verify(audits, never()).save(any(ContributionAuditEvent.class));
    verify(categories, never()).save(any(ContributionCategory.class));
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
    return "{\"name\":\"" + name + "\",\"type\":\"" + type + "\",\"currency\":\"" + currency
        + "\",\"active\":" + active + "}";
  }
}
