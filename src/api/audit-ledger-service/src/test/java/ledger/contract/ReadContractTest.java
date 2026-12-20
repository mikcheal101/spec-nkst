package ledger.contract;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import java.util.UUID;
import ledger.config.ErrorHandler;
import ledger.controller.AuditReadController;
import ledger.security.ScopeResolver;
import ledger.service.AuditReadService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Contract test for GET list and GET by identifier (US5, FR-014, FR-015).
 *
 * <p>Covers the read replies from contracts/audit-api.openapi.yaml.
 * List returns 200 with scoped items and the exact total, at most 100
 * per page. Bad ranges and bad filters return 400. Missing identity
 * returns 401. Denied scope returns 403. Rate breach returns 429.
 * Read one returns 200 with redacted output. Unknown identifier in
 * scope returns 404. Missing identity returns 401. Denied scope
 * returns 403.
 */
class ReadContractTest {

    private static final String LIST_PATH = "/audit-events";

    private MockMvc mockMvc;

    private AuditReadService readService;

    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        readService = mock(AuditReadService.class);
        AuditReadController controller = new AuditReadController(readService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ErrorHandler())
                .build();
    }

    @Test
    void listScopedEvents_returns200WithItemsAndExactTotal() throws Exception {
        when(readService.list(anyMap(), any(ScopeResolver.VerifiedCaller.class)))
                .thenReturn(pageOf(2, 2, 1, 20));

        mockMvc.perform(get(LIST_PATH).principal(caller()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.events").isArray())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(20));
    }

    @Test
    void listWithFilters_returns200WithExactTotal() throws Exception {
        when(readService.list(anyMap(), any(ScopeResolver.VerifiedCaller.class)))
                .thenReturn(pageOf(1, 1, 1, 20));

        mockMvc.perform(get(LIST_PATH)
                        .principal(caller())
                        .param("church_id", "7")
                        .param("actor_id", "user-1")
                        .param("outcome", "SUCCESS")
                        .param("correlation_id", UUID.randomUUID().toString())
                        .param("from", "2026-12-01T00:00:00Z")
                        .param("to", "2026-12-09T00:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.events").isArray())
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void listAboveMaxSize_returns200CappedAt100() throws Exception {
        when(readService.list(anyMap(), any(ScopeResolver.VerifiedCaller.class)))
                .thenReturn(pageOf(0, 250, 1, 100));

        mockMvc.perform(get(LIST_PATH)
                        .principal(caller())
                        .param("size", "500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(250))
                .andExpect(jsonPath("$.size").value(100));
    }

    @Test
    void listInvalidRange_returns400() throws Exception {
        when(readService.list(anyMap(), any(ScopeResolver.VerifiedCaller.class)))
                .thenThrow(new ErrorHandler.ValidationFailedException("to"));

        mockMvc.perform(get(LIST_PATH)
                        .principal(caller())
                        .param("from", "2026-12-09T00:00:00Z")
                        .param("to", "2026-12-01T00:00:00Z"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void listWithoutIdentity_returns401() throws Exception {
        mockMvc.perform(get(LIST_PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NO_IDENTITY"));
    }

    @Test
    void listDeniedScope_returns403() throws Exception {
        when(readService.list(anyMap(), any(ScopeResolver.VerifiedCaller.class)))
                .thenThrow(new ErrorHandler.ScopeDeniedException());

        mockMvc.perform(get(LIST_PATH)
                        .principal(caller())
                        .param("church_id", "8"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SCOPE_DENIED"));
    }

    @Test
    void listRateExceeded_returns429() throws Exception {
        when(readService.list(anyMap(), any(ScopeResolver.VerifiedCaller.class)))
                .thenThrow(new ErrorHandler.RateExceededException());

        mockMvc.perform(get(LIST_PATH).principal(caller()))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_EXCEEDED"));
    }

    @Test
    void readOne_returns200WithRedactedPayload() throws Exception {
        String id = UUID.randomUUID().toString();
        when(readService.readById(anyString(), any(ScopeResolver.VerifiedCaller.class)))
                .thenReturn(redactedNode(id));

        mockMvc.perform(get(LIST_PATH + "/" + id).principal(caller()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.event_id").value(id))
                .andExpect(jsonPath("$.payload.password").value("[REDACTED]"));
    }

    @Test
    void readOneWithoutIdentity_returns401() throws Exception {
        mockMvc.perform(get(LIST_PATH + "/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NO_IDENTITY"));
    }

    @Test
    void readOneDeniedScope_returns403() throws Exception {
        String id = UUID.randomUUID().toString();
        when(readService.readById(anyString(), any(ScopeResolver.VerifiedCaller.class)))
                .thenThrow(new ErrorHandler.ScopeDeniedException());

        mockMvc.perform(get(LIST_PATH + "/" + id).principal(caller()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SCOPE_DENIED"));
    }

    @Test
    void readOneUnknownIdentifier_returns404() throws Exception {
        String id = UUID.randomUUID().toString();
        when(readService.readById(anyString(), any(ScopeResolver.VerifiedCaller.class)))
                .thenThrow(new AuditReadService.EventNotFoundException());

        mockMvc.perform(get(LIST_PATH + "/" + id).principal(caller()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").exists());
    }

    @Test
    void listWithoutAuditReadPermission_returns403() throws Exception {
        mockMvc.perform(get(LIST_PATH).principal(callerWithoutAuditRead()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void readOneWithoutAuditReadPermission_returns403() throws Exception {
        mockMvc.perform(get(LIST_PATH + "/" + UUID.randomUUID())
                        .principal(callerWithoutAuditRead()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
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
        TestingAuthenticationToken token = new TestingAuthenticationToken(
                "reader", null, "ROLE_CHURCH_7", "AUDIT:READ");
        token.setAuthenticated(true);
        return token;
    }

    private TestingAuthenticationToken callerWithoutAuditRead() {
        TestingAuthenticationToken token = new TestingAuthenticationToken(
                "reader", null, "ROLE_CHURCH_7");
        token.setAuthenticated(true);
        return token;
    }
}
