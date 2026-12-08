package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.application.service.AuditLogService;
import com.mikkytrionze.auth.user.application.service.CredentialAuditService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Branch-gap cover for {@link CredentialAuditService#toAuditJson}: system-scoped payloads carry
 * a null resource id while keeping the Jackson-serialized envelope intact.
 */
@ExtendWith(MockitoExtension.class)
class CredentialAuditBranchCoverageGapTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Mock
    AuditLogService auditLogService;

    @Test
    void systemScopedPayloadSerializesWithANullResourceId() {
        CredentialAuditService service = new CredentialAuditService(auditLogService);

        String json = service.toAuditJson(CredentialAuditService.CREDENTIAL_BACKFILL_SUMMARY,
                null, "SUCCESS", "SUMMARY", null, "system");

        assertTrue(MAPPER.readTree(json).path("resourceId").isNull(),
                "system-scoped payload must carry a null resourceId: " + json);
        assertEquals(CredentialAuditService.CREDENTIAL_BACKFILL_SUMMARY,
                MAPPER.readTree(json).path("action").asText());
        assertEquals("SUCCESS", MAPPER.readTree(json).path("outcome").asText());
    }
}
