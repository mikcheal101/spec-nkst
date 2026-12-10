package ledger.contract;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import java.util.UUID;
import ledger.config.ErrorHandler;
import ledger.controller.IngestController;
import ledger.service.AuditAppendService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Contract test for POST ingest (US2, FR-006, FR-007).
 *
 * <p>Covers the ingest replies from contracts/audit-api.openapi.yaml.
 * New key returns 201. Same key returns 200 with the first identifier.
 * Missing key or bad body returns 400. Missing identity returns 401.
 * Denied scope returns 403. Changed payload on a known key returns 409.
 * Rate breach returns 429. Downstream fault returns 503.
 */
class IngestContractTest {

    private static final String INGEST_PATH = "/internal/audit-events";

    private static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

    private MockMvc mockMvc;

    private AuditAppendService appendService;

    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        appendService = mock(AuditAppendService.class);
        IngestController controller = new IngestController(appendService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ErrorHandler())
                .build();
    }

    @Test
    void postNewEvent_returns201WithIdentifier() throws Exception {
        String eventId = UUID.randomUUID().toString();
        when(appendService.append(any(), anyString(), anyString()))
                .thenReturn(new AuditAppendService.AppendOutcome(storedNode(eventId), false));

        mockMvc.perform(post(INGEST_PATH)
                        .principal(caller())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(IDEMPOTENCY_HEADER, UUID.randomUUID().toString())
                        .content(validBody()))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.event_id").value(eventId));
    }

    @Test
    void postDuplicateKey_returns200WithOriginalIdentifier() throws Exception {
        String eventId = UUID.randomUUID().toString();
        String key = UUID.randomUUID().toString();
        when(appendService.append(any(), anyString(), anyString()))
                .thenReturn(new AuditAppendService.AppendOutcome(storedNode(eventId), false))
                .thenReturn(new AuditAppendService.AppendOutcome(storedNode(eventId), true));

        String first = postIngest(key, validBody(), 201);
        String second = postIngest(key, validBody(), 200);

        org.junit.jupiter.api.Assertions.assertEquals(
                eventIdOf(first), eventIdOf(second));
        org.junit.jupiter.api.Assertions.assertEquals(eventId, eventIdOf(second));
    }

    @Test
    void postWithoutIdempotencyKey_returns400() throws Exception {
        mockMvc.perform(post(INGEST_PATH)
                        .principal(caller())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void postMalformedBody_returns400() throws Exception {
        mockMvc.perform(post(INGEST_PATH)
                        .principal(caller())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(IDEMPOTENCY_HEADER, UUID.randomUUID().toString())
                        .content("{not-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void postInvalidPayload_returns400() throws Exception {
        when(appendService.append(any(), anyString(), anyString()))
                .thenThrow(new ErrorHandler.ValidationFailedException("church_id"));

        mockMvc.perform(post(INGEST_PATH)
                        .principal(caller())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(IDEMPOTENCY_HEADER, UUID.randomUUID().toString())
                        .content(validBody()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void postWithoutIdentity_returns401() throws Exception {
        mockMvc.perform(post(INGEST_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(IDEMPOTENCY_HEADER, UUID.randomUUID().toString())
                        .content(validBody()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NO_IDENTITY"))
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void postForbiddenCaller_returns403() throws Exception {
        when(appendService.append(any(), anyString(), anyString()))
                .thenThrow(new ErrorHandler.ForbiddenException());

        mockMvc.perform(post(INGEST_PATH)
                        .principal(caller())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(IDEMPOTENCY_HEADER, UUID.randomUUID().toString())
                        .content(validBody()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void postConflictingKey_returns409() throws Exception {
        when(appendService.append(any(), anyString(), anyString()))
                .thenThrow(new ErrorHandler.KeyConflictException())
                .thenThrow(new ErrorHandler.EventIdConflictException());

        mockMvc.perform(post(INGEST_PATH)
                        .principal(caller())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(IDEMPOTENCY_HEADER, UUID.randomUUID().toString())
                        .content(validBody()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("KEY_CONFLICT"));

        mockMvc.perform(post(INGEST_PATH)
                        .principal(caller())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(IDEMPOTENCY_HEADER, UUID.randomUUID().toString())
                        .content(validBody()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EVENT_ID_CONFLICT"));
    }

    @Test
    void postRateExceeded_returns429() throws Exception {
        when(appendService.append(any(), anyString(), anyString()))
                .thenThrow(new ErrorHandler.RateExceededException());

        mockMvc.perform(post(INGEST_PATH)
                        .principal(caller())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(IDEMPOTENCY_HEADER, UUID.randomUUID().toString())
                        .content(validBody()))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_EXCEEDED"))
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void postRetryableFault_returns503() throws Exception {
        when(appendService.append(any(), anyString(), anyString()))
                .thenThrow(new ErrorHandler.RetryableFaultException());

        mockMvc.perform(post(INGEST_PATH)
                        .principal(caller())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(IDEMPOTENCY_HEADER, UUID.randomUUID().toString())
                        .content(validBody()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("RETRYABLE_FAULT"))
                .andExpect(jsonPath("$.message").exists());
    }

    private String postIngest(String key, String body, int expected) throws Exception {
        return mockMvc.perform(post(INGEST_PATH)
                        .principal(caller())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(IDEMPOTENCY_HEADER, key)
                        .content(body))
                .andExpect(status().is(expected))
                .andReturn().getResponse().getContentAsString();
    }

    private ObjectNode storedNode(String eventId) {
        ObjectNode node = mapper.createObjectNode();
        node.put("event_id", eventId);
        return node;
    }

    private String eventIdOf(String json) throws Exception {
        return mapper.readTree(json).path("event_id").asText();
    }

    private TestingAuthenticationToken caller() {
        TestingAuthenticationToken token =
                new TestingAuthenticationToken("auth-service", null, "ROLE_SERVICE");
        token.setAuthenticated(true);
        return token;
    }

    private String validBody() {
        return """
                {
                  "producer": "auth-service",
                  "event_type": "role.update",
                  "actor_id": "user-1",
                  "church_id": 7,
                  "occurred_at": "2026-12-09T10:00:00Z",
                  "event_schema_version": 1,
                  "payload": {"outcome": "success"}
                }
                """;
    }
}
