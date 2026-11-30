package com.mikkytrionze.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mikkytrionze.auth.common.application.service.ChurchAdminEventIdempotencyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class ChurchAdminEventIdempotencyServiceTest {

    @Autowired
    private ChurchAdminEventIdempotencyService idempotencyService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("delete from church_admin_processed_events");
    }

    @Test
    void sameEventIdIsRecordedExactlyOnce() {
        assertTrue(idempotencyService.shouldProcess("outbox-55"));
        assertTrue(idempotencyService.shouldProcess("outbox-55"));

        idempotencyService.markProcessed("outbox-55");
        idempotencyService.markProcessed("outbox-55");

        assertFalse(idempotencyService.shouldProcess("outbox-55"));
        assertEquals(1, jdbcTemplate.queryForObject(
                "select count(*) from church_admin_processed_events where event_id = ?",
                Integer.class, "outbox-55"));
    }

    @Test
    void blankEventIdIsAlwaysProcessedAndNeverRecorded() {
        assertTrue(idempotencyService.shouldProcess(null));
        assertTrue(idempotencyService.shouldProcess("  "));

        idempotencyService.markProcessed(null);
        idempotencyService.markProcessed("  ");

        assertEquals(0, jdbcTemplate.queryForObject(
                "select count(*) from church_admin_processed_events", Integer.class));
    }
}
