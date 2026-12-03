package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.infrastructure.observability.CredentialMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * T131. Every credential-lifecycle signal is registered through the shared meter registry and
 * no meter carries identity or credential data.
 */
class CredentialMetricsTest {

    private SimpleMeterRegistry registry;
    private CredentialMetrics metrics;

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        metrics = new CredentialMetrics(registry);
    }

    @Test
    void recordsTaggedGatedDenialsPerReason() {
        metrics.gatedDenial("GATED_ROUTE");
        metrics.gatedDenial("GATED_ROUTE");
        metrics.gatedDenial("STATE_UNDETERMINABLE");

        assertEquals(2.0, registry.get("auth.credential.gated.denials")
                .tag("reason", "GATED_ROUTE").counter().count());
        assertEquals(1.0, registry.get("auth.credential.gated.denials")
                .tag("reason", "STATE_UNDETERMINABLE").counter().count());
    }

    @Test
    void recordsProvisioningLatency() {
        metrics.provisioningLatency(Duration.ofMillis(25));

        assertEquals(1L, registry.get("auth.credential.provisioning.latency").timer().count());
    }

    @Test
    void recordsTaggedProvisioningFailures() {
        metrics.provisioningFailure("ISSUE");
        metrics.provisioningFailure("RESET");

        assertEquals(1.0, registry.get("auth.credential.provisioning.failures")
                .tag("reason", "ISSUE").counter().count());
        assertEquals(1.0, registry.get("auth.credential.provisioning.failures")
                .tag("reason", "RESET").counter().count());
    }

    @Test
    void recordsExpiredCredentialDenials() {
        metrics.expiredCredentialDenied();

        assertEquals(1.0, registry.get("auth.credential.expired.denials").counter().count());
    }

    @Test
    void backfillCountersIncrementOnlyForPositiveCounts() {
        metrics.backfillScanned(0);
        metrics.backfillScanned(-1);
        metrics.backfillScanned(7);
        metrics.backfillMatched(0);
        metrics.backfillMatched(-2);
        metrics.backfillMatched(3);

        assertEquals(7.0, registry.get("auth.credential.backfill.scanned").counter().count());
        assertEquals(3.0, registry.get("auth.credential.backfill.matched").counter().count());
        assertEquals(1, registry.find("auth.credential.backfill.scanned").counters().size());
    }
}
