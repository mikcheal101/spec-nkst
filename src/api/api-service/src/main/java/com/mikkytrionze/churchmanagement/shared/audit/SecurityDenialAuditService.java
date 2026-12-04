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

    private final AuditLogRepository auditLogRepository;
    private final PlatformTransactionManager transactionManager;

    public void recordDenied(String action, String resourceType, String resourceId, String reasonCode) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        try {
            // The commit happens inside this template, so a flush/commit failure is caught here
            // and can never replace the caller's denial exception with a 500.
            template.executeWithoutResult(status -> {
                Actor actor = currentActor();
                String correlationId = MDC.get("correlationId");
                if (correlationId == null || correlationId.isBlank()) {
                    correlationId = UUID.randomUUID().toString();
                }
                auditLogRepository.save(AuditLogEntity.builder()
                        .id(UUID.randomUUID().toString())
                        .occurredAt(Instant.now())
                        .actorUserId(actor.userId())
                        .actorUsername(actor.username())
                        .action(action == null || action.isBlank() ? "SECURITY_DENIED" : action)
                        .resourceType(resourceType == null || resourceType.isBlank() ? "UNKNOWN" : resourceType)
                        .resourceId(resourceId)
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
