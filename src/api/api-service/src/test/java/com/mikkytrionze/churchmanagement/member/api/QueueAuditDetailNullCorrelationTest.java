package com.mikkytrionze.churchmanagement.member.api;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Covers the null-correlation envelope of the queue-view audit detail so the
 * null-tolerant escape branch stays pinned.
 */
class QueueAuditDetailNullCorrelationTest {

    @Test
    void nullCorrelationRendersEmpty() {
        String json = QueueAuditDetail.of(List.of("ADMIN", "CLERK"), 7L, "PENDING",
                null, null, 0, 20, null);
        assertTrue(json.contains("\"correlationId\":\"\""), json);
    }
}
