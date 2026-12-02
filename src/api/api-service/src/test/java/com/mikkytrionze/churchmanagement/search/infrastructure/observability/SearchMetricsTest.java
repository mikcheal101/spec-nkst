package com.mikkytrionze.churchmanagement.search.infrastructure.observability;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** T022 - metrics exist and never require query text. */
class SearchMetricsTest {

    @Test
    void recordsEverySearchAndOutboxMeter() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        SearchMetrics metrics = new SearchMetrics(registry);

        metrics.recordQueryDuration(Duration.ofMillis(12));
        metrics.recordQueryFallback();
        metrics.recordOutboxPending(3);
        metrics.recordDispatchFailure();
        metrics.recordDispatchTerminal();
        metrics.recordReindexDuration(Duration.ofMillis(20));

        assertThat(registry.find("search.query.duration").timer()).isNotNull();
        assertThat(registry.find("search.query.fallback").counter().count()).isEqualTo(1.0);
        assertThat(registry.find("search.index.outbox.pending").gauge().value()).isEqualTo(3.0);
        assertThat(registry.find("search.index.dispatch.failure").counter().count()).isEqualTo(1.0);
        assertThat(registry.find("search.index.dispatch.terminal").counter().count()).isEqualTo(1.0);
        assertThat(registry.find("search.reindex.duration").timer()).isNotNull();
    }
}
