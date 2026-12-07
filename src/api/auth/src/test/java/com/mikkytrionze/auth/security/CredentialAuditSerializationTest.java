package com.mikkytrionze.auth.security;

import com.mikkytrionze.auth.common.application.service.AuditLogService;
import com.mikkytrionze.auth.user.application.service.CredentialAuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * T018 (fail-first, before T019). FR-016 through FR-020 plus research R-07.
 *
 * <p>One audit event per authentication/rotation outcome, serialized with Jackson
 * {@code ObjectMapper} only (Constitution IX: no string concatenation), carrying identifiers
 * and reason codes but never plaintext passwords, tokens, or secrets.
 *
 * <p>Expected T019 API (does not exist yet — this test must FAIL until T019 lands):
 * {@code CredentialAuditService#toAuditJson(String, Long, String, String, Long, String)}
 * returning the Jackson-serialized audit payload. T019 must keep the existing
 * {@code CredentialAuditService(AuditLogService)} constructor working.
 */
@ExtendWith(MockitoExtension.class)
class CredentialAuditSerializationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** FR-016/FR-017: every authentication and rotation outcome writes exactly one event. */
    private static final List<String> AUTH_AND_ROTATION_OUTCOMES = List.of(
            CredentialAuditService.CREDENTIAL_ISSUED,
            CredentialAuditService.CREDENTIAL_ISSUE_FAILED,
            CredentialAuditService.CREDENTIAL_ROTATED,
            CredentialAuditService.CREDENTIAL_ROTATION_DENIED,
            CredentialAuditService.CREDENTIAL_RESET,
            CredentialAuditService.CREDENTIAL_EXPIRED_DENIED,
            CredentialAuditService.SECURITY_STATE_DENIED);

    private static final String PLAINTEXT_PASSWORD = "T3mp!Passw0rd-019-failfirst";
    private static final String ACCESS_TOKEN = "019-test-access-sentinel-not-a-token";
    private static final String REFRESH_TOKEN = "019-test-refresh-sentinel-not-a-token";
    private static final String INTERNAL_SECRET = "019-test-internal-sentinel-not-a-secret";

    @Mock AuditLogService auditLogService;

    private CredentialAuditService service;

    @BeforeEach
    void setUp() {
        service = new CredentialAuditService(auditLogService);
    }

    @Test
    void eachAuthAndRotationOutcomeEmitsExactlyOneAuditEvent() {
        for (String action : AUTH_AND_ROTATION_OUTCOMES) {
            service.record(action, 42L, "SUCCESS", "SAFE_REASON", 7L, "admin");
        }

        for (String action : AUTH_AND_ROTATION_OUTCOMES) {
            verify(auditLogService, times(1)).record(eq(action), eq("USER"), eq("42"),
                    eq("SUCCESS"), eq("SAFE_REASON"), eq(7L), eq("admin"),
                    isNull(), isNull(), isNull(), isNull());
        }
        assertEquals(AUTH_AND_ROTATION_OUTCOMES.size(),
                mockingDetails(auditLogService).getInvocations().size(),
                "exactly one audit event per auth/rotation outcome, no more, no fewer");
    }

    @Test
    void auditPayloadSerializesWithJacksonObjectMapper() {
        String json = service.toAuditJson(
                CredentialAuditService.CREDENTIAL_ROTATED, 42L, "SUCCESS", "ROTATED", 42L, "user");

        Map<?, ?> tree = MAPPER.readValue(json, Map.class);
        assertEquals(CredentialAuditService.CREDENTIAL_ROTATED, tree.get("action"));
        assertEquals("42", String.valueOf(tree.get("resourceId")));
        assertEquals("SUCCESS", tree.get("outcome"));
        assertEquals("ROTATED", tree.get("reasonCode"));

        assertEquals(MAPPER.writeValueAsString(MAPPER.readTree(json)), json,
                "payload must be canonical Jackson ObjectMapper output, not string concatenation");
    }

    @Test
    void serializedAuditPayloadCarriesNoSecrets() {
        String json = service.toAuditJson(
                CredentialAuditService.CREDENTIAL_ROTATED, 42L, "SUCCESS", "ROTATED", 42L, "user");

        Object tree = MAPPER.readValue(json, Object.class);
        for (String secret : List.of(PLAINTEXT_PASSWORD, ACCESS_TOKEN, REFRESH_TOKEN, INTERNAL_SECRET)) {
            assertFalse(treeContains(tree, secret),
                    "serialized audit payload leaked a secret value");
            assertFalse(json.contains(secret), "serialized audit payload leaked a secret value");
        }
    }

    /** Escaped JSON can hide a raw substring, so inspect parsed leaf values instead. */
    private static boolean treeContains(Object node, String needle) {
        if (node instanceof String text) {
            return text.contains(needle);
        }
        if (node instanceof Map<?, ?> map) {
            return map.values().stream().anyMatch(value -> treeContains(value, needle));
        }
        if (node instanceof List<?> list) {
            return list.stream().anyMatch(value -> treeContains(value, needle));
        }
        return false;
    }
}
