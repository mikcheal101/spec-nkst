package com.mikkytrionze.churchmanagement.dashboard.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import org.junit.jupiter.api.Test;

/**
 * HYG-US3-MAG-002/MAG-012 wiring test. Pool capacity and the counter budget resolve from
 * the {@code dashboard.counters.*} namespace; these tests pin the documented defaults
 * and that the configured pool size is honored.
 */
class DashboardExecutorConfigTest {

    @Test
    void configuredPoolSizeIsHonored() {
        ExecutorService pool = new DashboardExecutorConfig(3).dashboardExecutor();
        try {
            assertEquals(3, ((ThreadPoolExecutor) pool).getCorePoolSize());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void poolSizeDefaultIsSixteen() throws Exception {
        Constructor<DashboardExecutorConfig> ctor =
                DashboardExecutorConfig.class.getDeclaredConstructor(int.class);
        String expression = ctor.getParameters()[0]
                .getAnnotation(org.springframework.beans.factory.annotation.Value.class).value();
        assertEquals("${dashboard.counters.pool-size:16}", expression);
    }

    @Test
    void counterTimeoutDefaultIsOneSecond() throws Exception {
        Constructor<?> ctor = null;
        for (Constructor<?> candidate :
                com.mikkytrionze.churchmanagement.dashboard.application.service.DashboardServiceImpl.class
                        .getDeclaredConstructors()) {
            if (candidate.getParameterCount() == 8) {
                ctor = candidate;
            }
        }
        assertTrue(ctor != null, "expected the 8-arg autowired constructor");
        String expression = ctor.getParameters()[7]
                .getAnnotation(org.springframework.beans.factory.annotation.Value.class).value();
        assertEquals("${dashboard.counters.timeout-ms:1000}", expression);
    }
}
