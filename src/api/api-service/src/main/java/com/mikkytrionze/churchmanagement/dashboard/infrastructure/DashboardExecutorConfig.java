package com.mikkytrionze.churchmanagement.dashboard.infrastructure;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Shared, bounded pool for dashboard remote counters. Creating a pool per request caused thread
 * churn and unbounded fan-out under load.
 *
 * <p>Pool capacity and the counter budget (see {@code DashboardServiceImpl}) are deployment
 * facts: both resolve from the {@code dashboard.counters.*} configuration namespace
 * (HYG-US3-MAG-002, HYG-US3-MAG-012) with the current values as documented defaults.</p>
 */
@Configuration
public class DashboardExecutorConfig {

    private final int poolSize;

    public DashboardExecutorConfig(@Value("${dashboard.counters.pool-size:16}") int poolSize) {
        this.poolSize = poolSize;
    }

    /**
     * Each dashboard request fans out three remote counters; a shared pool must be large enough to
     * absorb concurrent requests without queuing inside the counter budget.
     */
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
        return Executors.newFixedThreadPool(poolSize, factory);
    }
}
