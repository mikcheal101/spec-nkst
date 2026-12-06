package com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mikkytrionze.churchmanagement.churchAdmin.application.service.ChurchAdminEventOutbox;
import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;

/**
 * HYG-US3-MAG-006/MAG-010 wiring test. Each outbox default is stated once as a named
 * constant and referenced by both the field initializer and the {@code @Value} default
 * expression; the truncation bound is shared with the column mapping.
 */
class OutboxDefaultsTest {

    @Test
    void memberOutboxDefaultsAreSingleSourced() throws Exception {
        assertEquals(512, MemberEventOutbox.MAX_LAST_ERROR_CHARS);
        assertEquals(60_000L, MemberEventOutbox.DEFAULT_STALE_LEASE_MS);
        assertEquals(100, MemberEventOutbox.DEFAULT_BATCH_SIZE);

        assertTrue(valueOf(MemberEventOutbox.class, "setStaleLeaseMs", long.class)
                .contains("members.outbox.lease-ms"));
        assertTrue(valueOf(MemberEventOutbox.class, "setBatchSize", int.class)
                .contains("members.outbox.batch-size"));
    }

    @Test
    void churchAdminOutboxDefaultsAreSingleSourced() throws Exception {
        assertEquals(60_000L, ChurchAdminEventOutbox.DEFAULT_STALE_LEASE_MS);
        assertEquals(100, ChurchAdminEventOutbox.DEFAULT_BATCH_SIZE);

        assertTrue(valueOf(ChurchAdminEventOutbox.class, "setStaleLeaseMs", long.class)
                .contains("church-admin.outbox.lease-ms"));
        assertTrue(valueOf(ChurchAdminEventOutbox.class, "setBatchSize", int.class)
                .contains("church-admin.outbox.batch-size"));
    }

    private static String valueOf(Class<?> type, String method, Class<?> param) throws Exception {
        Method setter = type.getDeclaredMethod(method, param);
        setter.setAccessible(true);
        return setter.getAnnotation(Value.class).value();
    }
}
