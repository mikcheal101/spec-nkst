package com.mikkytrionze.churchmanagement.search.application.service;

import com.mikkytrionze.churchmanagement.search.infrastructure.config.SearchProperties;
import java.lang.management.ManagementFactory;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** T065 - per-instance lease identity for outbox claims. */
@Component
public class SearchOutboxLease {

    private final String workerId = ManagementFactory.getRuntimeMXBean().getName();

    public String workerId() {
        return workerId == null ? "search-worker" : workerId.substring(0, Math.min(workerId.length(), 64));
    }

    public Instant expiry(SearchProperties properties) {
        return Instant.now().minusMillis(properties.getOutbox().getLeaseMs());
    }
}
