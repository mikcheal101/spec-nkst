package com.mikkytrionze.churchmanagement.dashboard.infrastructure;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Shared, bounded pool for dashboard remote counters. Creating a pool per request caused thread
 * churn and unbounded fan-out under load.
 */
@Configuration
public class DashboardExecutorConfig {

    /**
     * Each dashboard request fans out three remote counters; a shared pool must be large enough to
     * absorb concurrent requests without queuing inside the one-second counter budget.
     */
    private static final int POOL_SIZE = 16;

    @Bean(destroyMethod = "shutdown")
    public ExecutorService dashboardExecutor() {
        ThreadFactory factory = new ThreadFactory() {
            private final AtomicInteger counter = new AtomicInteger();

            @Override
            public Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, "dashboard-counter-" + counter.incrementAndGet());
                thread.setDaemon(true);
                return thread;
            }
        };
        return Executors.newFixedThreadPool(POOL_SIZE, factory);
    }
}
