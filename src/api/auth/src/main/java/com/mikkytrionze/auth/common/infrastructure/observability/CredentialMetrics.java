package com.mikkytrionze.auth.common.infrastructure.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Credential-lifecycle metrics. Micrometer registers every meter through the existing actuator
 * {@link MeterRegistry}; no counter ever carries a credential, hash, or identity value.
 */
@Component
@RequiredArgsConstructor
public class CredentialMetrics {

    private static final String GATED_DENIALS = "auth.credential.gated.denials";
    private static final String PROVISIONING_LATENCY = "auth.credential.provisioning.latency";
    private static final String PROVISIONING_FAILURES = "auth.credential.provisioning.failures";
    private static final String EXPIRED_DENIALS = "auth.credential.expired.denials";
    private static final String BACKFILL_SCANNED = "auth.credential.backfill.scanned";
    private static final String BACKFILL_MATCHED = "auth.credential.backfill.matched";

    private final MeterRegistry meterRegistry;

    /** A request was denied because credential/onboarding state was unresolved or gated. */
    public void gatedDenial(String reason) {
        Counter.builder(GATED_DENIALS)
                .description("Requests denied by the fail-closed security-state gate")
                .tag("reason", reason)
                .register(meterRegistry)
                .increment();
    }

    /** Time spent issuing or resetting a credential. */
    public void provisioningLatency(Duration duration) {
        Timer.builder(PROVISIONING_LATENCY)
                .description("Credential issue/reset latency")
                .register(meterRegistry)
                .record(duration);
    }

    /** A credential issuance/reset failed; the reason is a stable code, never a secret. */
    public void provisioningFailure(String reason) {
        Counter.builder(PROVISIONING_FAILURES)
                .description("Credential issue/reset failures")
                .tag("reason", reason)
                .register(meterRegistry)
                .increment();
    }

    /** An expired temporary credential was rejected. */
    public void expiredCredentialDenied() {
        Counter.builder(EXPIRED_DENIALS)
                .description("Authentication attempts rejected for an expired temporary credential")
                .register(meterRegistry)
                .increment();
    }

    public void backfillScanned(long count) {
        if (count <= 0) return;
        Counter.builder(BACKFILL_SCANNED)
                .description("Accounts scanned by the predictable-credential backfill")
                .register(meterRegistry)
                .increment(count);
    }

    public void backfillMatched(long count) {
        if (count <= 0) return;
        Counter.builder(BACKFILL_MATCHED)
                .description("Accounts flagged by the predictable-credential backfill")
                .register(meterRegistry)
                .increment(count);
    }
}
