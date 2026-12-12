package contrib.contract;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import contrib.config.ErrorHandler;
import contrib.controller.AdminAuditController;
import contrib.domain.ContributionAuditEvent;
import contrib.domain.ContributionAuditEvent.EntityType;
import contrib.repository.ContributionAuditEventRepository;
import contrib.security.ScopeResolver;
import contrib.service.AuditTrailService;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Contract test for GET /admin/audit-events.
 *
 * <p>Covers the bare array shape with exactly id, actorId, action, entityType,
 * entityId, reasonCode, occurredAt. Filters forward to the church-scoped
 * service, unknown entity types and malformed dates return 400 with a code,
 * and a conflicting church scope returns 403 SCOPE_DENIED with zero records.
 * The reply carries no church id and no secret field.
 */
class AdminAuditContractTest {

  private static final String PATH = "/admin/audit-events";
  private static final String GATEWAY_PATH = "/api/v1/admin/audit-events";
  private static final Instant OCCURRED = Instant.parse("2026-12-10T10:00:00Z");

  private MockMvc mockMvc;
  private ContributionAuditEventRepository repository;
  private AuditTrailService service;

  @BeforeEach
  void setUp() {
    repository = mock(ContributionAuditEventRepository.class);
    service = new AuditTrailService(repository);
    JsonMapper mapper = JsonMapper.builder()
        .configure(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS, false).build();
    mockMvc = MockMvcBuilders.standaloneSetup(new AdminAuditController(service))
        .setControllerAdvice(new ErrorHandler())
        .setMessageConverters(new JacksonJsonHttpMessageConverter(mapper))
        .build();
  }

  @Test
  void eventsReturnBareArrayWithExactSafeFields() throws Exception {
    when(repository.search(7L, null, null, null, null)).thenReturn(List.of(
        event(2L, "CATEGORY_UPDATED", EntityType.CATEGORY, 9L, "ADMIN_REQUEST"),
        event(1L, "CONTRIBUTION_SETTLED", EntityType.CONTRIBUTION, 8L, "WEBHOOK")));

    mockMvc.perform(get(PATH).principal(caller("ROLE_CHURCH_7", "ROLE_CHURCH_ADMIN")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(2)))
        .andExpect(jsonPath("$[0].*", hasSize(7)))
        .andExpect(jsonPath("$[0].id").value(2))
        .andExpect(jsonPath("$[0].actorId").value("admin-1"))
        .andExpect(jsonPath("$[0].action").value("CATEGORY_UPDATED"))
        .andExpect(jsonPath("$[0].entityType").value("CATEGORY"))
        .andExpect(jsonPath("$[0].entityId").value(9))
        .andExpect(jsonPath("$[0].reasonCode").value("ADMIN_REQUEST"))
        .andExpect(jsonPath("$[0].occurredAt").value("2026-12-10T10:00:00Z"))
        .andExpect(jsonPath("$[0].churchId").doesNotExist())
        .andExpect(jsonPath("$[0].payload").doesNotExist());
  }

  @Test
  void gatewayPathServesTheSameScopedTrail() throws Exception {
    when(repository.search(7L, null, null, null, null)).thenReturn(List.of(
        event(1L, "CATEGORY_CREATED", EntityType.CATEGORY, 9L, "ADMIN_REQUEST")));

    mockMvc.perform(get(GATEWAY_PATH).principal(caller("ROLE_CHURCH_7", "ROLE_CHURCH_ADMIN")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].entityType").value("CATEGORY"));
  }

  @Test
  void eventsForwardEveryFilter() throws Exception {
    Instant from = Instant.parse("2026-12-01T00:00:00Z");
    Instant to = Instant.parse("2026-12-09T00:00:00Z");
    when(repository.search(7L, EntityType.CATEGORY, "CATEGORY_CREATED", from, to))
        .thenReturn(List.of(event(1L, "CATEGORY_CREATED", EntityType.CATEGORY, 9L, "ADMIN")));

    mockMvc.perform(get(PATH).principal(caller("ROLE_CHURCH_7", "ROLE_CHURCH_ADMIN"))
            .param("entity_type", " category ")
            .param("action", " CATEGORY_CREATED ")
            .param("from", from.toString())
            .param("to", to.toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)));

    verify(repository).search(7L, EntityType.CATEGORY, "CATEGORY_CREATED", from, to);
  }

  @Test
  void blankFiltersMeanUnfiltered() throws Exception {
    when(repository.search(7L, null, null, null, null)).thenReturn(List.of());

    mockMvc.perform(get(PATH).principal(caller("ROLE_CHURCH_7", "ROLE_CHURCH_ADMIN"))
            .param("entity_type", " ")
            .param("action", "")
            .param("from", "  ")
            .param("to", ""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(0)));

    verify(repository).search(7L, null, null, null, null);
  }

  @Test
  void nullAndBlankFiltersMeanUnfiltered() {
    when(repository.search(7L, null, null, null, null)).thenReturn(List.of());
    ScopeResolver.VerifiedCaller caller =
        new ScopeResolver.VerifiedCaller("admin-1", Set.of("7"), true);

    assertTrue(service.trail(null, caller).isEmpty());
    assertTrue(service.trail(Map.of("entity_type", " ", "action", " ",
        "from", " ", "to", " "), caller).isEmpty());

    verify(repository, times(2)).search(7L, null, null, null, null);
  }

  @Test
  void unknownEntityTypeReturns400WithCode() throws Exception {
    mockMvc.perform(get(PATH).principal(caller("ROLE_CHURCH_7", "ROLE_CHURCH_ADMIN"))
            .param("entity_type", "MEMBER"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

    verifyNoInteractions(repository);
  }

  @Test
  void malformedDateReturns400WithCode() throws Exception {
    mockMvc.perform(get(PATH).principal(caller("ROLE_CHURCH_7", "ROLE_CHURCH_ADMIN")).param("from", "not-a-date"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    mockMvc.perform(get(PATH).principal(caller("ROLE_CHURCH_7", "ROLE_CHURCH_ADMIN")).param("to", "2026-13-01"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

    verifyNoInteractions(repository);
  }

  @Test
  void conflictingChurchScopeReturns403WithZeroRecords() throws Exception {
    mockMvc.perform(get(PATH).principal(caller("ROLE_CHURCH_7", "ROLE_CHURCH_8")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_DENIED"))
        .andExpect(jsonPath("$[0].id").doesNotExist());

    verifyNoInteractions(repository);
  }

  @Test
  void nonNumericChurchScopeReturns403() throws Exception {
    TestingAuthenticationToken token = caller();
    token.setDetails(Map.of("churchId", "church-a"));

    mockMvc.perform(get(PATH).principal(token))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_DENIED"));

    verifyNoInteractions(repository);
  }

  @Test
  void missingIdentityReturns401() throws Exception {
    mockMvc.perform(get(PATH))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("NO_IDENTITY"));

    TestingAuthenticationToken unauthenticated = caller("ROLE_CHURCH_7", "ROLE_CHURCH_ADMIN");
    unauthenticated.setAuthenticated(false);
    mockMvc.perform(get(PATH).principal(unauthenticated))
        .andExpect(status().isUnauthorized());
    mockMvc.perform(get(PATH).principal(named(null)))
        .andExpect(status().isUnauthorized());
    mockMvc.perform(get(PATH).principal(named("   ")))
        .andExpect(status().isUnauthorized());

    verifyNoInteractions(repository);
  }

  private static TestingAuthenticationToken caller(String... authorities) {
    TestingAuthenticationToken token =
        new TestingAuthenticationToken("admin-1", null, authorities);
    token.setAuthenticated(true);
    return token;
  }

  private static Authentication named(String name) {
    Authentication auth = mock(Authentication.class);
    when(auth.isAuthenticated()).thenReturn(true);
    when(auth.getName()).thenReturn(name);
    return auth;
  }

  private static ContributionAuditEvent event(long id, String action, EntityType type,
      long entityId, String reason) {
    ContributionAuditEvent event = new ContributionAuditEvent(7L, "admin-1", action,
        type, entityId, reason, OCCURRED);
    try {
      Field field = ContributionAuditEvent.class.getDeclaredField("id");
      field.setAccessible(true);
      field.set(event, id);
    } catch (ReflectiveOperationException ex) {
      throw new IllegalStateException(ex);
    }
    return event;
  }
}
