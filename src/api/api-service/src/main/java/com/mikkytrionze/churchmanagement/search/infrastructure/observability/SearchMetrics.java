package com.mikkytrionze.churchmanagement.search.infrastructure.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import org.springframework.stereotype.Component;

/**
 * T022 - metrics for the search read path and the outbox dispatcher. Tags and logs never carry
 * query text, credentials, or PII.
 */
@Component
public class SearchMetrics {

    private final MeterRegistry registry;
    private final Counter queryFallback;
    private final Counter dispatchFailure;
    private final Counter dispatchTerminal;

    public SearchMetrics(MeterRegistry registry) {
        this.registry = registry;
        this.queryFallback = Counter.builder("search.query.fallback")
                .description("Search queries served by the scoped MySQL fallback")
                .register(registry);
        this.dispatchFailure = Counter.builder("search.index.dispatch.failure")
                .description("Search outbox dispatch attempts that failed and will retry")
                .register(registry);
        this.dispatchTerminal = Counter.builder("search.index.dispatch.terminal")
                .description("Search outbox rows that reached terminal FAILED")
                .register(registry);
    }

    public void recordQueryDuration(Duration duration) {
        Timer.builder("search.query.duration")
                .description("Elasticsearch search query duration")
                .register(registry)
                .record(duration);
    }

    public void recordQueryFallback() {
        queryFallback.increment();
    }

    public void recordOutboxPending(long pending) {
        registry.gauge("search.index.outbox.pending", pending);
    }

    public void recordDispatchFailure() {
        dispatchFailure.increment();
    }

    public void recordDispatchTerminal() {
        dispatchTerminal.increment();
    }

    public void recordReindexDuration(Duration duration) {
        Timer.builder("search.reindex.duration")
                .description("Administrative search reindex duration")
                .register(registry)
                .record(duration);
    }
}
