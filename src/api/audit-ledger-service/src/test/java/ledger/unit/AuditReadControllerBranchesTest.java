package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ledger.config.ErrorHandler;
import ledger.controller.AuditReadController;
import ledger.domain.RedactionService;
import ledger.repository.ScopedAuditQuery;
import ledger.security.ScopeResolver;
import ledger.service.AuditReadService;
import ledger.service.RedactionEgressHook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Branch coverage for AuditReadController scoping helpers and direct-call denials. */
class AuditReadControllerBranchesTest {

  private AuditReadService readService;
  private AuditReadController controller;
  private MockMvc mockMvc;
  private final ObjectMapper mapper = new ObjectMapper();

  @BeforeEach
  void setUp() {
    readService = mock(AuditReadService.class);
    controller = new AuditReadController(readService);
    mockMvc = MockMvcBuilders.standaloneSetup(controller)
        .setControllerAdvice(new ErrorHandler())
        .build();
  }

  @Test
  void listAsSuperAdmin_usesSuperAdminPath() throws Exception {
    when(readService.listAsSuperAdmin(anyMap(), anyString())).thenReturn(page(1));
    mockMvc.perform(get("/audit-events").principal(superAdmin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(1));
    verify(readService).listAsSuperAdmin(anyMap(), anyString());
  }

  @Test
  void readOneAsSuperAdmin_usesSuperAdminPath() throws Exception {
    String id = UUID.randomUUID().toString();
    when(readService.readByIdAsSuperAdmin(anyString(), anyString())).thenReturn(node(id));
    mockMvc.perform(get("/audit-events/" + id).principal(superAdmin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.event_id").value(id));
  }

  @Test
  void listNullFilters_resolvesToEmptyMap() {
    Authentication auth = churchCaller("reader", "ROLE_CHURCH_7", "AUDIT:READ");
    when(readService.list(anyMap(), any(ScopeResolver.VerifiedCaller.class))).thenReturn(page(0));
    ResponseEntity<JsonNode> reply = controller.list((Map<String, String>) null, auth);
    assertEquals(200, reply.getStatusCode().value());
    verify(readService).list(org.mockito.ArgumentMatchers.eq(Map.of()),
        any(ScopeResolver.VerifiedCaller.class));
  }

  @Test
  void churchIdsOf_collectsAuthoritiesAndDetailsCollection() {
    TestingAuthenticationToken auth =
        churchCaller("reader", "ROLE_CHURCH_7", "CHURCH_9", "ROLE_USER", "AUDIT:READ");
    Map<String, Object> details = new HashMap<>();
    java.util.List<Object> many = new ArrayList<>();
    many.add("11");
    many.add(null);
    many.add("  ");
    many.add(12);
    details.put("churchIds", many);
    auth.setDetails(details);
    when(readService.list(anyMap(), any(ScopeResolver.VerifiedCaller.class))).thenReturn(page(0));
    controller.list(Map.of(), auth);
    ScopeResolver.VerifiedCaller caller = captureCaller();
    assertTrue(caller.churchIds().contains("7"));
    assertTrue(caller.churchIds().contains("9"));
    assertTrue(caller.churchIds().contains("11"));
    assertTrue(caller.churchIds().contains("12"));
  }

  @Test
  void churchIdsOf_collectsSingleValueKeysAndSkipsBlanks() {
    TestingAuthenticationToken auth = churchCaller("reader", "AUDIT:READ");
    Map<String, Object> details = new HashMap<>();
    details.put("churchId", "21");
    details.put("church_id", "  ");
    details.put("church", 22);
    auth.setDetails(details);
    when(readService.list(anyMap(), any(ScopeResolver.VerifiedCaller.class))).thenReturn(page(0));
    controller.list(Map.of(), auth);
    ScopeResolver.VerifiedCaller caller = captureCaller();
    assertTrue(caller.churchIds().contains("21"));
    assertTrue(caller.churchIds().contains("22"));
  }

  @Test
  void churchIdsOf_skipsNullAndBlankAuthorities() {
    Authentication auth = mock(Authentication.class);
    Collection<GrantedAuthority> authorities = new ArrayList<>();
    authorities.add(null);
    authorities.add(granted("   "));
    authorities.add(granted("ROLE_CHURCH_   "));
    authorities.add(granted("ROLE_USER"));
    authorities.add(granted("AUDIT:READ"));
    when(auth.getAuthorities()).thenAnswer(inv -> authorities);
    when(auth.isAuthenticated()).thenReturn(true);
    when(auth.getName()).thenReturn("reader");
    when(readService.list(anyMap(), any(ScopeResolver.VerifiedCaller.class))).thenReturn(page(0));
    controller.list(Map.of(), auth);
    assertTrue(captureCaller().churchIds().isEmpty());
  }

  @Test
  void listUnauthenticated_returns401() throws Exception {
    TestingAuthenticationToken auth = churchCaller("reader", "ROLE_CHURCH_7");
    auth.setAuthenticated(false);
    mockMvc.perform(get("/audit-events").principal(auth)).andExpect(status().isUnauthorized());
  }

  @Test
  void listBlankName_returns401() throws Exception {
    mockMvc.perform(get("/audit-events").principal(churchCaller("   ", "ROLE_CHURCH_7")))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("NO_IDENTITY"));
  }

  @Test
  void listNullName_returns401() {
    Authentication auth = mock(Authentication.class);
    when(auth.isAuthenticated()).thenReturn(true);
    when(auth.getName()).thenReturn(null);
    when(auth.getAuthorities()).thenReturn(List.of());
    try {
      controller.list(Map.of(), auth);
    } catch (ErrorHandler.NoIdentityException expected) {
      return;
    }
    throw new AssertionError("expected NoIdentityException");
  }

  @Test
  void listAnonymous_returns401() throws Exception {
    mockMvc.perform(get("/audit-events"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("NO_IDENTITY"));
  }

  @Test
  void isSuperAdmin_nullAuthoritiesDeniesWithoutPermission() {
    Authentication auth = mock(Authentication.class);
    when(auth.getAuthorities()).thenReturn(null);
    when(auth.isAuthenticated()).thenReturn(true);
    when(auth.getName()).thenReturn("reader");
    try {
      controller.list(Map.of(), auth);
    } catch (ErrorHandler.ForbiddenException expected) {
      return;
    }
    throw new AssertionError("expected ForbiddenException");
  }

  @Test
  void isSuperAdmin_nullEntry_skipsWithoutMatch() {
    Authentication auth = mock(Authentication.class);
    Collection<GrantedAuthority> authorities = new ArrayList<>();
    authorities.add(null);
    authorities.add(granted("AUDIT:READ"));
    when(auth.getAuthorities()).thenAnswer(inv -> authorities);
    when(auth.isAuthenticated()).thenReturn(true);
    when(auth.getName()).thenReturn("reader");
    when(readService.list(anyMap(), any(ScopeResolver.VerifiedCaller.class))).thenReturn(page(0));
    controller.list(Map.of(), auth);
    verify(readService).list(anyMap(), any(ScopeResolver.VerifiedCaller.class));
  }

  @Test
  void handleNotFound_returns404WithCorrelationHeader() {
    HttpServletRequest request = mock(HttpServletRequest.class);
    when(request.getHeader("X-Correlation-Id")).thenReturn("corr-1");
    ResponseEntity<ErrorHandler.ErrorResponse> reply =
        controller.handleNotFound(new AuditReadService.EventNotFoundException(), request);
    assertEquals(404, reply.getStatusCode().value());
    assertEquals("NOT_FOUND", reply.getBody().code());
    assertEquals("corr-1", reply.getBody().correlationId());
  }

  @Test
  void handleNotFound_blankHeader_generatesCorrelationId() {
    HttpServletRequest request = mock(HttpServletRequest.class);
    when(request.getHeader("X-Correlation-Id")).thenReturn("  ");
    ResponseEntity<ErrorHandler.ErrorResponse> reply =
        controller.handleNotFound(new AuditReadService.EventNotFoundException(), request);
    assertEquals(404, reply.getStatusCode().value());
    assertNotNull(reply.getBody().correlationId());
  }

  @Test
  void handleNotFound_nullRequest_generatesCorrelationId() {
    ResponseEntity<ErrorHandler.ErrorResponse> reply =
        controller.handleNotFound(new AuditReadService.EventNotFoundException(), null);
    assertEquals(404, reply.getStatusCode().value());
    assertNotNull(reply.getBody().correlationId());
  }

  @Test
  void directList_nullCaller_returns401Denial() {
    ResponseEntity<JsonNode> reply = controller.list("7", null);
    assertEquals(401, reply.getStatusCode().value());
    assertEquals("NO_IDENTITY", reply.getBody().get("code").asText());
  }

  @Test
  void directList_nullChurchId_returns200() {
    ScopeResolver.VerifiedCaller caller = new ScopeResolver.VerifiedCaller("r", java.util.Set.of(), true);
    when(readService.list(anyMap(), any(ScopeResolver.VerifiedCaller.class))).thenReturn(page(2));
    ResponseEntity<JsonNode> reply = controller.list((String) null, caller);
    assertEquals(200, reply.getStatusCode().value());
    assertEquals(2, reply.getBody().get("total").asInt());
  }

  @Test
  void directList_scopeDenied_returns403Denial() {
    ScopeResolver.VerifiedCaller caller = new ScopeResolver.VerifiedCaller("r", java.util.Set.of(), true);
    when(readService.list(anyMap(), any(ScopeResolver.VerifiedCaller.class)))
        .thenThrow(new ErrorHandler.ScopeDeniedException());
    ResponseEntity<JsonNode> reply = controller.list("8", caller);
    assertEquals(403, reply.getStatusCode().value());
    assertEquals("SCOPE_DENIED", reply.getBody().get("code").asText());
  }

  @Test
  void directList_validationFailed_returns400Denial() {
    ScopeResolver.VerifiedCaller caller = new ScopeResolver.VerifiedCaller("r", java.util.Set.of(), true);
    when(readService.list(anyMap(), any(ScopeResolver.VerifiedCaller.class)))
        .thenThrow(new ErrorHandler.ValidationFailedException("church_id"));
    ResponseEntity<JsonNode> reply = controller.list("bad church id !!", caller);
    assertEquals(400, reply.getStatusCode().value());
    assertEquals("VALIDATION_FAILED", reply.getBody().get("code").asText());
    assertEquals(0, reply.getBody().get("events").size());
  }

  @Test
  void serviceOnlyPrincipalWithAuditReadButNoChurchScope_denies403() throws Exception {
    ScopedAuditQuery scoped = mock(ScopedAuditQuery.class);
    RedactionEgressHook egress =
        new RedactionEgressHook(new RedactionService(mapper), mapper);
    AuditReadController closed = new AuditReadController(
        new AuditReadService(scoped, egress, mapper));
    MockMvc closedMvc = MockMvcBuilders.standaloneSetup(closed)
        .setControllerAdvice(new ErrorHandler())
        .build();
    TestingAuthenticationToken service =
        new TestingAuthenticationToken("svc-ledger", null, "ROLE_SERVICE", "AUDIT:READ");
    service.setAuthenticated(true);
    String id = UUID.randomUUID().toString();

    closedMvc.perform(get("/audit-events").principal(service))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_DENIED"));
    closedMvc.perform(get("/audit-events/" + id).principal(service))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_DENIED"));
  }

  private ScopeResolver.VerifiedCaller captureCaller() {
    ArgumentCaptor<ScopeResolver.VerifiedCaller> captor =
        ArgumentCaptor.forClass(ScopeResolver.VerifiedCaller.class);
    verify(readService).list(anyMap(), captor.capture());
    return captor.getValue();
  }

  private TestingAuthenticationToken churchCaller(String name, String... authorities) {
    TestingAuthenticationToken token = new TestingAuthenticationToken(name, null, authorities);
    token.setAuthenticated(true);
    return token;
  }

  private TestingAuthenticationToken superAdmin() {
    TestingAuthenticationToken token = new TestingAuthenticationToken(
        "boss", null, "ROLE_SUPER_ADMIN", "AUDIT:READ");
    token.setAuthenticated(true);
    return token;
  }

  private GrantedAuthority granted(String authority) {
    GrantedAuthority granted = mock(GrantedAuthority.class);
    when(granted.getAuthority()).thenReturn(authority);
    return granted;
  }

  private ObjectNode page(int total) {
    ObjectNode body = mapper.createObjectNode();
    body.set("events", mapper.createArrayNode());
    body.put("total", total);
    return body;
  }

  private ObjectNode node(String id) {
    ObjectNode body = mapper.createObjectNode();
    body.put("event_id", id);
    return body;
  }
}
