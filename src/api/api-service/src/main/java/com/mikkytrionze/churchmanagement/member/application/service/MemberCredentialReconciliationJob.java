package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * T147. Bounded, feature-flagged reconciliation for committed members whose credential link was
 * lost (a missed or DLQ'd {@code member-created} event). It only calls the idempotent internal
 * relink endpoint; it never creates an account, issues a credential, publishes {@code user-updated},
 * saves/resurrects a member, or touches a rolled-back (deleted) member.
 *
 * <p>A Redis lease makes the run single-owner across instances. Each member is retried with bounded
 * backoff, and exhaustion is recorded as a metric + structured log reason.</p>
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "members.provisioning-reconciliation.enabled", havingValue = "true")
public class MemberCredentialReconciliationJob {

    static final String LEASE_KEY = "members:credential-reconciliation:lease";
    private static final String LINKED_METRIC = "members.credential.reconciliation.linked";
    private static final String EXHAUSTED_METRIC = "members.credential.reconciliation.exhausted";
    private static final String SCANNED_METRIC = "members.credential.reconciliation.scanned";

    private final MemberRepository memberRepository;
    private final CredentialProvisioningClient credentialProvisioningClient;
    private final StringRedisTemplate redisTemplate;
    private final MeterRegistry meterRegistry;
    private final int olderThanMinutes;
    private final int batchSize;
    private final int maxAttempts;
    private final long backoffMs;
    private final long leaseSeconds;
    private final String workerId = UUID.randomUUID().toString();

    public MemberCredentialReconciliationJob(
            MemberRepository memberRepository,
            CredentialProvisioningClient credentialProvisioningClient,
            // Optional: without a Redis template the job still runs (single-instance/dev/test
            // profiles) but cannot take the cross-instance lease.
            ObjectProvider<StringRedisTemplate> redisProvider,
            MeterRegistry meterRegistry,
            @Value("${members.provisioning-reconciliation.older-than-minutes:10}") int olderThanMinutes,
            @Value("${members.provisioning-reconciliation.batch-size:50}") int batchSize,
            @Value("${members.provisioning-reconciliation.max-attempts:3}") int maxAttempts,
            @Value("${members.provisioning-reconciliation.backoff-ms:200}") long backoffMs,
            @Value("${members.provisioning-reconciliation.lease-seconds:120}") long leaseSeconds) {
        this.memberRepository = memberRepository;
        this.credentialProvisioningClient = credentialProvisioningClient;
        this.redisTemplate = redisProvider == null ? null : redisProvider.getIfAvailable();
        this.meterRegistry = meterRegistry;
        this.olderThanMinutes = Math.max(0, olderThanMinutes);
        this.batchSize = Math.max(1, batchSize);
        this.maxAttempts = Math.max(1, maxAttempts);
        this.backoffMs = Math.max(0L, backoffMs);
        this.leaseSeconds = Math.max(1L, leaseSeconds);
    }

    @Scheduled(fixedDelayString = "${members.provisioning-reconciliation.delay-ms:60000}")
    public void reconcile() {
        if (!acquireLease()) {
            return;
        }
        try {
            runReconciliation();
        } finally {
            releaseLease();
        }
    }

    private void runReconciliation() {
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(olderThanMinutes);
        List<Member> candidates = memberRepository.findUnlinkedCreatedBefore(
                cutoff, PageRequest.of(0, batchSize));
        if (candidates.isEmpty()) {
            return;
        }
        counter(SCANNED_METRIC).increment(candidates.size());

        int linked = 0;
        int exhausted = 0;
        for (Member member : candidates) {
            if (member.isDeleted() || member.getUserId() != null || member.getTel() == null
                    || member.getTel().isBlank()) {
                continue;
            }
            if (relinkWithRetries(member)) {
                linked++;
            } else {
                exhausted++;
            }
        }
        if (linked > 0) {
            counter(LINKED_METRIC).increment(linked);
        }
        if (exhausted > 0) {
            counter(EXHAUSTED_METRIC).increment(exhausted);
            log.warn("Credential reconciliation exhausted retries for {} member(s) in this run", exhausted);
        }
    }

    private boolean relinkWithRetries(Member member) {
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            if (credentialProvisioningClient.relink(member.getId(), member.getTel())) {
                return true;
            }
            if (attempt < maxAttempts && backoffMs > 0) {
                try {
                    Thread.sleep(backoffMs);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
        }
        log.warn("Credential reconciliation gave up for member {} after {} attempt(s) reason=RELINK_EXHAUSTED",
                member.getId(), maxAttempts);
        return false;
    }

    private boolean acquireLease() {
        if (redisTemplate == null) {
            return true;
        }
        try {
            Boolean acquired = redisTemplate.opsForValue()
                    .setIfAbsent(LEASE_KEY, workerId, Duration.ofSeconds(leaseSeconds));
            return Boolean.TRUE.equals(acquired);
        } catch (RuntimeException unavailable) {
            // Fail closed: another instance may own the run and duplication is worse than a delay.
            log.warn("Credential reconciliation lease unavailable: {}", unavailable.getClass().getSimpleName());
            return false;
        }
    }

    private void releaseLease() {
        if (redisTemplate == null) {
            return;
        }
        try {
            if (workerId.equals(redisTemplate.opsForValue().get(LEASE_KEY))) {
                redisTemplate.delete(LEASE_KEY);
            }
        } catch (RuntimeException unavailable) {
            log.debug("Credential reconciliation lease release skipped: {}", unavailable.getClass().getSimpleName());
        }
    }

    private Counter counter(String name) {
        return Counter.builder(name).register(meterRegistry);
    }
}
