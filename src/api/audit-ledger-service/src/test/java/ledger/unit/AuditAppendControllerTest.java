package ledger.unit;

import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import ledger.config.ErrorHandler;
import ledger.controller.AuditAppendController;
import ledger.service.AuditReadService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

// Unit tests for AuditAppendController (feature 021-audit-log-ledger).
// Thin GET-only facade over AuditReadService; plain JUnit 5 + Mockito,
// standalone MockMvc with real ErrorHandler advice. No Spring context.
class AuditAppendControllerTest {

  private static final String BASE_PATH = "/internal/audit-events";

  private MockMvc mockMvc;

  private AuditReadService readService;

  private final ObjectMapper mapper = new ObjectMapper();

  @BeforeEach
  void setUp() {
    readService = mock(AuditReadService.class);
    mockMvc = MockMvcBuilders.standaloneSetup(new AuditAppendController(readService))
        .setControllerAdvice(new ErrorHandler())
        .build();
  }

  @Test
  void readOne_returns200WithRedactedPayload() throws Exception {
    String id = UUID.randomUUID().toString();
    when(readService.readById(anyString(), anyString())).thenReturn(redactedNode(id));

    mockMvc.perform(get(BASE_PATH + "/{eventId}", id).principal(caller()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.event_id").value(id))
        .andExpect(jsonPath("$.payload.password").value("[REDACTED]"));

    verify(readService).readById(id, "reader");
  }

  @Test
  void list_returns200WithPageAndExactTotal() throws Exception {
    when(readService.list(anyMap(), anyString())).thenReturn(pageOf(2, 2, 1, 20));

    mockMvc.perform(get(BASE_PATH).principal(caller()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.events").isArray())
        .andExpect(jsonPath("$.total").value(2))
        .andExpect(jsonPath("$.page").value(1))
        .andExpect(jsonPath("$.size").value(20));
  }

  @Test
  void readOneWithoutIdentity_returns401() throws Exception {
    mockMvc.perform(get(BASE_PATH + "/{eventId}", UUID.randomUUID()))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("NO_IDENTITY"));
  }

  @Test
  void listWithoutIdentity_returns401() throws Exception {
    mockMvc.perform(get(BASE_PATH))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("NO_IDENTITY"));
  }

  @Test
  void readOneBlankId_returns400() throws Exception {
    mockMvc.perform(get(BASE_PATH + "/{eventId}", " ").principal(caller()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
  }

  @Test
  void readOneScopeDenied_returns403() throws Exception {
    when(readService.readById(anyString(), anyString()))
        .thenThrow(new ErrorHandler.ScopeDeniedException());

    mockMvc.perform(get(BASE_PATH + "/{eventId}", UUID.randomUUID()).principal(caller()))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_DENIED"));
  }

  @Test
  void readOneUnknownIdentifier_returns404() throws Exception {
    when(readService.readById(anyString(), anyString()))
        .thenThrow(new AuditReadService.EventNotFoundException());

    mockMvc.perform(get(BASE_PATH + "/{eventId}", UUID.randomUUID()).principal(caller()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").exists());
  }

  private ObjectNode pageOf(int items, int total, int page, int size) {
    ArrayNode array = mapper.createArrayNode();
    for (int index = 0; index < items; index++) {
      array.add(redactedNode(UUID.randomUUID().toString()));
    }
    ObjectNode node = mapper.createObjectNode();
    node.set("events", array);
    node.put("total", total);
    node.put("page", page);
    node.put("size", size);
    return node;
  }

  private ObjectNode redactedNode(String eventId) {
    ObjectNode payload = mapper.createObjectNode();
    payload.put("password", "[REDACTED]");
    payload.put("outcome", "success");
    ObjectNode node = mapper.createObjectNode();
    node.put("event_id", eventId);
    node.put("church_id", 7);
    node.set("payload", payload);
    return node;
  }

  private TestingAuthenticationToken caller() {
    TestingAuthenticationToken token =
        new TestingAuthenticationToken("reader", null, "ROLE_SERVICE");
    token.setAuthenticated(true);
    return token;
  }
}
