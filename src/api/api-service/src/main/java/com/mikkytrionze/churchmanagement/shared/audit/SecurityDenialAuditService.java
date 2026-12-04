package com.mikkytrionze.churchmanagement.shared.audit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;

/**
 * Durable audit trail for denied security decisions. A denial is committed in its own
 * transaction so a rolled-back business transaction still leaves the denial evidence, and a
 * failure to persist the audit never replaces the caller's exception.
 *
 * <p>Only stable codes and identifiers are stored: never credentials, free-form personal data,
 * request bodies, or tokens.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SecurityDenialAuditService {

    public static final String OUTCOME_DENIED = "DENIED";

    /**
     * A denial is evidence, not a per-request log line. A hostile caller can retry the same
     * forbidden resource thousands of times, so identical actor/action/resource denials are
     * coalesced inside this window and the tracking map is hard-bounded.
     */
    private static final long THROTTLE_WINDOW_NANOS = TimeUnit.SECONDS.toNanos(5);
    private static final int MAX_THROTTLE_KEYS = 2048;
    private static final int MAX_RESOURCE_ID_LENGTH = 128;

    private final AuditLogRepository auditLogRepository;
    private final PlatformTransactionManager transactionManager;
    private final ConcurrentMap<String, Long> recentDenials = new ConcurrentHashMap<>();

    public void recordDenied(String action, String resourceType, String resourceId, String reasonCode) {
        Actor actor = currentActor();
        String effectiveAction = action == null || action.isBlank() ? "SECURITY_DENIED" : action;
        String effectiveResourceType = resourceType == null || resourceType.isBlank() ? "UNKNOWN" : resourceType;
        String boundedResourceId = resourceId != null && resourceId.length() > MAX_RESOURCE_ID_LENGTH
                ? resourceId.substring(0, MAX_RESOURCE_ID_LENGTH)
                : resourceId;
        String throttleKey = String.join("|",
                actor.userId() == null ? "-" : actor.userId().toString(),
                actor.username(),
                effectiveAction,
                effectiveResourceType,
                boundedResourceId == null ? "-" : boundedResourceId,
                reasonCode == null ? "-" : reasonCode);
        if (isDuplicate(throttleKey)) {
            return;
        }

        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        try {
            // The commit happens inside this template, so a flush/commit failure is caught here
            // and can never replace the caller's denial exception with a 500.
            template.executeWithoutResult(status -> {
                String correlationId = MDC.get("correlationId");
                if (correlationId == null || correlationId.isBlank()) {
                    correlationId = UUID.randomUUID().toString();
                }
                auditLogRepository.save(AuditLogEntity.builder()
                        .id(UUID.randomUUID().toString())
                        .occurredAt(Instant.now())
                        .actorUserId(actor.userId())
                        .actorUsername(actor.username())
                        .action(effectiveAction)
                        .resourceType(effectiveResourceType)
                        .resourceId(boundedResourceId)
                        .outcome(OUTCOME_DENIED)
                        .reasonCode(reasonCode)
                        .correlationId(correlationId)
                        .build());
            });
        } catch (RuntimeException auditFailure) {
            // The denial decision stands even when the audit store is unavailable.
            log.warn("Security denial audit could not be persisted: code={}", reasonCode, auditFailure);
        }
    }

    /** Atomic per-key check so concurrent retries of one denial write a single row. */
    private boolean isDuplicate(String throttleKey) {
        long now = System.nanoTime();
        boolean[] duplicate = {false};
        recentDenials.compute(throttleKey, (ignored, previous) -> {
            if (previous != null && now - previous < THROTTLE_WINDOW_NANOS) {
                duplicate[0] = true;
                return previous;
            }
            return now;
        });
        pruneIfOversized(now);
        return duplicate[0];
    }

    private void pruneIfOversized(long now) {
        if (recentDenials.size() <= MAX_THROTTLE_KEYS) {
            return;
        }
        long cutoff = now - THROTTLE_WINDOW_NANOS;
        recentDenials.entrySet().removeIf(entry -> entry.getValue() < cutoff);
        // Best-effort hard bound for a sustained burst from many distinct keys.
        for (String key : recentDenials.keySet()) {
            if (recentDenials.size() <= MAX_THROTTLE_KEYS) {
                return;
            }
            recentDenials.remove(key);
        }
    }

    private Actor currentActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            return new Actor(null, "unknown");
        }
        Long userId = null;
        Object details = authentication.getDetails();
        if (details instanceof Map<?, ?> map && map.get("uid") instanceof Number number) {
            userId = number.longValue();
        }
        String username = authentication.getName();
        return new Actor(userId, username == null || username.isBlank() ? "unknown" : username);
    }

    private record Actor(Long userId, String username) {
    }
}
