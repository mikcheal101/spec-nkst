package com.mikkytrionze.churchmanagement.search.infrastructure.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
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
    private final AtomicLong pendingOutbox = new AtomicLong();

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
        // Register the gauge once against a mutable holder. Micrometer binds a gauge to the
        // first Number it sees, so re-registering with a fresh long would freeze the value.
        Gauge.builder("search.index.outbox.pending", pendingOutbox, AtomicLong::doubleValue)
                .description("Search outbox rows waiting to be dispatched")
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
        pendingOutbox.set(pending);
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
