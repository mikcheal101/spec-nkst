package com.mikkytrionze.churchmanagement.churchAdmin.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * T081 round-5: pins both {@code SubChurchAdminAssignmentAudit#onCreate}
 * branches (JaCoCo line 23): absent timestamp is stamped, preset is kept.
 */
class CovPushProfSearchRound5AuditTest {

    @Test
    void onCreateStampsTimestampWhenAbsent() {
        SubChurchAdminAssignmentAudit audit = SubChurchAdminAssignmentAudit.builder().build();

        audit.onCreate();

        assertNotNull(audit.getCreatedAt());
    }

    @Test
    void onCreateKeepsPresetTimestamp() {
        Instant preset = Instant.parse("2026-01-02T03:04:05Z");
        SubChurchAdminAssignmentAudit audit = SubChurchAdminAssignmentAudit.builder()
                .createdAt(preset).build();

        audit.onCreate();

        assertSame(preset, audit.getCreatedAt());
        assertEquals(preset, audit.getCreatedAt());
    }
}
