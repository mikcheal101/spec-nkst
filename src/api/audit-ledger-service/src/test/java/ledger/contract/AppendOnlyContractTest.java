package ledger.contract;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.either;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Contract test for append-only paths (US1, SC-003, SC-004, FR-001).
 *
 * <p>Create path accepts one event and returns 201.
 * Update and delete paths stay absent: each PUT, PATCH, and DELETE
 * to the ledger returns 405 or a defined denial with zero side effects.
 * Uses its own MySQL container with the Liquibase changelog, and a church-7
 * caller per request, so the test proves route shape, not the mTLS
 * layer (covered by T025).</p>
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Testcontainers
class AppendOnlyContractTest {

    private static final String CREATE_PATH = "/internal/audit-events";

    private static final String COLLECTION_PATH = "/audit-events";

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("audit_ledger_append_contract")
            .withUsername("root")
            .withPassword("test")
            .withCommand("--log-bin-trust-function-creators=1");

    @Autowired
    private MockMvc mockMvc;

    @Test
    void postValidEvent_returns201WithIdentifier() throws Exception {
        mockMvc.perform(post(CREATE_PATH)
                        .principal(caller())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .header("X-Correlation-ID", UUID.randomUUID().toString())
                        .content(validIngestBody()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.event_id").exists());
    }

    @Test
    void putToCollection_returnsDenialWithZeroSideEffects() throws Exception {
        String key = UUID.randomUUID().toString();
        String id = createOneEvent(key);
        String before = readBody(id);

        mockMvc.perform(put(COLLECTION_PATH)
                        .principal(caller())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validIngestBody()))
                .andExpect(status().is(either(is(405)).or(is(403))));

        assertRecordUnchanged(id, before);
    }

    @Test
    void putToItem_returnsDenialWithZeroSideEffects() throws Exception {
        String id = createOneEvent(UUID.randomUUID().toString());
        String before = readBody(id);

        mockMvc.perform(put(COLLECTION_PATH + "/" + id)
                        .principal(caller())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validIngestBody()))
                .andExpect(status().is(either(is(405)).or(is(403))));

        assertRecordUnchanged(id, before);
    }

    @Test
    void patchToItem_returnsDenialWithZeroSideEffects() throws Exception {
        String id = createOneEvent(UUID.randomUUID().toString());
        String before = readBody(id);

        mockMvc.perform(patch(COLLECTION_PATH + "/" + id)
                        .principal(caller())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"tamper\"}"))
                .andExpect(status().is(either(is(405)).or(is(403))));

        assertRecordUnchanged(id, before);
    }

    @Test
    void deleteToItem_returnsDenialAndKeepsRecordReadable() throws Exception {
        String id = createOneEvent(UUID.randomUUID().toString());
        String before = readBody(id);

        mockMvc.perform(delete(COLLECTION_PATH + "/" + id)
                        .principal(caller()))
                .andExpect(status().is(either(is(405)).or(is(403))));

        assertRecordUnchanged(id, before);
    }

    @Test
    void deleteToCollection_returnsDenial() throws Exception {
        mockMvc.perform(delete(COLLECTION_PATH)
                        .principal(caller()))
                .andExpect(status().is(either(is(405)).or(is(403))));
    }

    @Test
    void denialBody_usesDefinedCodeWhenForbidden() throws Exception {
        String id = createOneEvent(UUID.randomUUID().toString());

        MvcResult result = mockMvc.perform(delete(COLLECTION_PATH + "/" + id)
                        .principal(caller()))
                .andExpect(status().is(either(is(405)).or(is(403))))
                .andReturn();

        if (result.getResponse().getStatus() == 403) {
            mockMvc.perform(delete(COLLECTION_PATH + "/" + id)
                            .principal(caller()))
                    .andExpect(jsonPath("$.code", containsString("FORBIDDEN")));
        }
    }

    private String createOneEvent(String idempotencyKey) throws Exception {
        MvcResult result = mockMvc.perform(post(CREATE_PATH)
                        .principal(caller())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", idempotencyKey)
                        .header("X-Correlation-ID", UUID.randomUUID().toString())
                        .content(validIngestBody()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.event_id").exists())
                .andReturn();
        String body = result.getResponse().getContentAsString();
        return body.replaceAll(".*\"event_id\"\\s*:\\s*\"([^\"]+)\".*", "$1");
    }

    private String readBody(String id) throws Exception {
        MvcResult result = mockMvc.perform(get(COLLECTION_PATH + "/" + id)
                        .principal(caller()))
                .andExpect(status().isOk())
                .andReturn();
        return result.getResponse().getContentAsString();
    }

    private void assertRecordUnchanged(String id, String before) throws Exception {
        MvcResult after = mockMvc.perform(get(COLLECTION_PATH + "/" + id)
                        .principal(caller()))
                .andExpect(status().isOk())
                .andReturn();
        org.junit.jupiter.api.Assertions.assertEquals(
                before, after.getResponse().getContentAsString());
    }

    private TestingAuthenticationToken caller() {
        TestingAuthenticationToken token = new TestingAuthenticationToken(
                "contract-test", null, "ROLE_CHURCH_7", "AUDIT:READ");
        token.setAuthenticated(true);
        return token;
    }

    private String validIngestBody() {
        return """
                {
                  "producer": "auth-service",
                  "event_type": "authentication.attempt",
                  "actor_id": "user-1",
                  "actor_role": "MEMBER",
                  "actor_scope": "church:7",
                  "church_id": 7,
                  "target_type": "MEMBER",
                  "target_id": "user-1",
                  "category": "SECURITY",
                  "action": "authentication.attempt",
                  "source_service": "auth-service",
                  "outcome": "SUCCESS",
                  "occurred_at": "2026-12-09T10:00:00Z",
                  "event_schema_version": 1,
                  "payload": {"outcome": "success"}
                }
                """;
    }
}
