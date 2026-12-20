package ledger.contract;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import ledger.config.ErrorHandler;
import ledger.controller.AuditReadController;
import ledger.security.ScopeResolver;
import ledger.service.AuditReadService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Contract test for ledger mutation paths (US3, SC-008, FR-030).
 *
 * <p>The ledger is append-only. PUT, PATCH, and DELETE on the collection
 * and on one item each return 405 with the fixed METHOD_NOT_ALLOWED body.
 * The canonical read path is /audit, so GET stays allowed on both routes.
 *
 * <p>The 405 assertions stay honest because this module's established
 * contract harness is standalone MockMvc: no security filter chain runs,
 * so dispatch reaches MVC and answers 405 for every unmapped method
 * without a principal. GET cases authenticate with AUDIT:READ, which the
 * controller requires before any read runs.
 */
class MethodNotAllowedContractTest {

    private static final String COLLECTION_PATH = "/audit";

    private static final String CORRELATION_HEADER = "X-Correlation-Id";

    private MockMvc mockMvc;

    private AuditReadService readService;

    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        readService = mock(AuditReadService.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new AuditReadController(readService))
                .setControllerAdvice(new ErrorHandler())
                .build();
    }

    @Test
    void putIsNotAllowed() throws Exception {
        assertMethodNotAllowed(put(COLLECTION_PATH));
        assertMethodNotAllowed(put(itemPath()));
    }

    @Test
    void patchIsNotAllowed() throws Exception {
        assertMethodNotAllowed(patch(COLLECTION_PATH));
        assertMethodNotAllowed(patch(itemPath()));
    }

    @Test
    void deleteIsNotAllowed() throws Exception {
        assertMethodNotAllowed(delete(COLLECTION_PATH));
        assertMethodNotAllowed(delete(itemPath()));
    }

    @Test
    void methodNotAllowedUsesFixedBodyAndEchoesCorrelation() throws Exception {
        mockMvc.perform(put(COLLECTION_PATH).header(CORRELATION_HEADER, "corr-405"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"))
                .andExpect(jsonPath("$.message").value("Method not allowed."))
                .andExpect(jsonPath("$.correlationId").value("corr-405"));
    }

    @Test
    void getCollectionStaysAllowed() throws Exception {
        when(readService.list(anyMap(), any(ScopeResolver.VerifiedCaller.class)))
                .thenReturn(mapper.createObjectNode());

        mockMvc.perform(get(COLLECTION_PATH).principal(caller()))
                .andExpect(status().isOk());
    }

    @Test
    void getItemStaysAllowed() throws Exception {
        String id = UUID.randomUUID().toString();
        ObjectNode body = mapper.createObjectNode();
        body.put("event_id", id);
        when(readService.readById(anyString(), any(ScopeResolver.VerifiedCaller.class)))
                .thenReturn(body);

        mockMvc.perform(get(COLLECTION_PATH + "/" + id).principal(caller()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.event_id").value(id));
    }

    private void assertMethodNotAllowed(MockHttpServletRequestBuilder request)
            throws Exception {
        mockMvc.perform(request)
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    private String itemPath() {
        return COLLECTION_PATH + "/" + UUID.randomUUID();
    }

    private TestingAuthenticationToken caller() {
        TestingAuthenticationToken token = new TestingAuthenticationToken(
                "reader", null, "ROLE_CHURCH_7", "AUDIT:READ");
        token.setAuthenticated(true);
        return token;
    }
}
