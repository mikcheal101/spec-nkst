package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import ledger.config.ErrorHandler;
import ledger.controller.AuditAppendController;
import ledger.controller.IngestController;
import ledger.service.AuditAppendService;
import ledger.service.AuditReadService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

// Branch coverage for AuditAppendController + IngestController guards
// (feature 021-audit-log-ledger). Complements AuditAppendControllerTest and
// IngestContractTest: covers requireSubject denial arms, blank-key arms,
// null readOne id, correlation header arms, and filter forwarding.
// Plain JUnit 5 + Mockito, standalone MockMvc, no Spring context.
class ControllerBranchesTest {

  private static final String PATH = "/internal/audit-events";
  private static final String KEY_HEADER = "Idempotency-Key";
  private static final String CORR_HEADER = "X-Correlation-Id";

  private MockMvc appendMvc;
  private MockMvc ingestMvc;
  private AuditReadService readService;
  private AuditAppendService appendService;
  private AuditAppendController appendController;
  private IngestController ingestController;
  private final ObjectMapper mapper = new ObjectMapper();

  @BeforeEach
  void setUp() {
    readService = mock(AuditReadService.class);
    appendService = mock(AuditAppendService.class);
    appendController = new AuditAppendController(readService);
    ingestController = new IngestController(appendService);
    appendMvc = MockMvcBuilders.standaloneSetup(appendController)
        .setControllerAdvice(new ErrorHandler())
        .build();
    ingestMvc = MockMvcBuilders.standaloneSetup(ingestController)
        .setControllerAdvice(new ErrorHandler())
        .build();
  }

  @Test
  void appendReadUnauthenticated_returns401() throws Exception {
    TestingAuthenticationToken auth = caller("reader");
    auth.setAuthenticated(false);
    appendMvc.perform(get(PATH + "/{id}", UUID.randomUUID()).principal(auth))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("NO_IDENTITY"));
  }

  @Test
  void appendReadBlankName_returns401() throws Exception {
    appendMvc.perform(get(PATH + "/{id}", UUID.randomUUID()).principal(caller("   ")))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("NO_IDENTITY"));
  }

  @Test
  void appendRequireSubjectNullName_directThrows() {
    Authentication auth = mock(Authentication.class);
    when(auth.isAuthenticated()).thenReturn(true);
    when(auth.getName()).thenReturn(null);
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> appendController.readOne("event-1", auth));
  }

  @Test
  void appendRequireSubjectNullCaller_directThrows() {
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> appendController.readOne("event-1", null));
  }

  @Test
  void appendReadNullId_directThrows() {
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> appendController.readOne(null, callerAuth("reader")));
  }

  @Test
  void appendListWithFilters_forwardsFilters() throws Exception {
    when(readService.list(anyMap(), anyString())).thenReturn(page(1));
    appendMvc.perform(get(PATH).param("church_id", "7")
            .param("event_type", "role.update").principal(caller("reader")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(1));
    verify(readService).list(
        argThat(filters -> "7".equals(filters.get("church_id"))
            && "role.update".equals(filters.get("event_type"))),
        eq("reader"));
  }

  @Test
  void appendNotFoundWithCorrelation_usesHeader() {
    HttpServletRequest request = mock(HttpServletRequest.class);
    when(request.getHeader(CORR_HEADER)).thenReturn("corr-9");
    ResponseEntity<ErrorHandler.ErrorResponse> reply = appendController.handleNotFound(
        new AuditReadService.EventNotFoundException(), request);
    assertEquals(404, reply.getStatusCode().value());
    assertEquals("corr-9", reply.getBody().correlationId());
  }

  @Test
  void appendNotFoundBlankCorrelation_generatesId() {
    HttpServletRequest request = mock(HttpServletRequest.class);
    when(request.getHeader(CORR_HEADER)).thenReturn("  ");
    ResponseEntity<ErrorHandler.ErrorResponse> reply = appendController.handleNotFound(
        new AuditReadService.EventNotFoundException(), request);
    assertEquals(404, reply.getStatusCode().value());
    assertNotNull(reply.getBody().correlationId());
  }

  @Test
  void appendNotFoundMissingCorrelation_generatesId() {
    HttpServletRequest request = mock(HttpServletRequest.class);
    when(request.getHeader(CORR_HEADER)).thenReturn(null);
    ResponseEntity<ErrorHandler.ErrorResponse> reply = appendController.handleNotFound(
        new AuditReadService.EventNotFoundException(), request);
    assertEquals(404, reply.getStatusCode().value());
    assertEquals("NOT_FOUND", reply.getBody().code());
    assertNotNull(reply.getBody().correlationId());
  }

  @Test
  void ingestUnauthenticated_returns401() throws Exception {
    TestingAuthenticationToken auth = caller("writer");
    auth.setAuthenticated(false);
    ingestMvc.perform(post(PATH).principal(auth)
            .contentType(MediaType.APPLICATION_JSON)
            .header(KEY_HEADER, "key-1").content("{}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("NO_IDENTITY"));
  }

  @Test
  void ingestBlankName_returns401() throws Exception {
    ingestMvc.perform(post(PATH).principal(caller("  "))
            .contentType(MediaType.APPLICATION_JSON)
            .header(KEY_HEADER, "key-1").content("{}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("NO_IDENTITY"));
  }

  @Test
  void ingestNullName_directThrows() {
    Authentication auth = mock(Authentication.class);
    when(auth.isAuthenticated()).thenReturn(true);
    when(auth.getName()).thenReturn(null);
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> ingestController.ingest("key-1", mapper.createObjectNode(), auth));
  }

  @Test
  void ingestBlankAndWhitespaceKey_returns400() throws Exception {
    ingestMvc.perform(post(PATH).principal(caller("writer"))
            .contentType(MediaType.APPLICATION_JSON)
            .header(KEY_HEADER, "   ").content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    ingestMvc.perform(post(PATH).principal(caller("writer"))
            .contentType(MediaType.APPLICATION_JSON)
            .header(KEY_HEADER, "").content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
  }

  @Test
  void ingestTrimsKeyAndSubject() throws Exception {
    ObjectNode stored = mapper.createObjectNode();
    stored.put("event_id", "event-1");
    when(appendService.append(any(), anyString(), anyString()))
        .thenReturn(new AuditAppendService.AppendOutcome(stored, false));
    ingestMvc.perform(post(PATH).principal(caller("  writer  "))
            .contentType(MediaType.APPLICATION_JSON)
            .header(KEY_HEADER, "  key-1  ").content("{}"))
        .andExpect(status().isCreated());
    verify(appendService).append(any(), eq("key-1"), eq("writer"));
  }

  private TestingAuthenticationToken caller(String name) {
    TestingAuthenticationToken token =
        new TestingAuthenticationToken(name, null, "ROLE_SERVICE");
    token.setAuthenticated(true);
    return token;
  }

  private Authentication callerAuth(String name) {
    Authentication auth = mock(Authentication.class);
    when(auth.isAuthenticated()).thenReturn(true);
    when(auth.getName()).thenReturn(name);
    return auth;
  }

  private ObjectNode page(int total) {
    ObjectNode node = mapper.createObjectNode();
    node.set("events", mapper.createArrayNode());
    node.put("total", total);
    return node;
  }
}
