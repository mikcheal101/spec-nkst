package com.mikkytrionze.churchmanagement.shared.audit;

import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Writes and reads the local {@code USER_ROLE_ASSIGNED} trail used to flag role holders whose
 * assignment has independent provenance. A row is only written by an actual role-assignment
 * path ({@code createDeacon}/{@code makeElder}); a field-only deacon update writes none.
 */
@Service
@RequiredArgsConstructor
public class RoleAssignmentProvenanceService {

    public static final String ACTION = "USER_ROLE_ASSIGNED";
    public static final String VERIFIED = "VERIFIED";
    public static final String UNVERIFIED = "UNVERIFIED";

    private final AuditLogRepository auditLogRepository;

    @Transactional(propagation = Propagation.REQUIRED)
    public void recordAssigned(Long actorUserId, String actorUsername, Long targetUserId) {
        if (targetUserId == null) {
            return;
        }
        String correlationId = MDC.get("correlationId");
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
        }
        auditLogRepository.save(AuditLogEntity.builder()
                .id(UUID.randomUUID().toString())
                .occurredAt(Instant.now())
                .actorUserId(actorUserId)
                .actorUsername(actorUsername == null || actorUsername.isBlank() ? "unknown" : actorUsername)
                .action(ACTION)
                .resourceType("USER")
                .resourceId(String.valueOf(targetUserId))
                .outcome("SUCCESS")
                .correlationId(correlationId)
                .build());
    }

    /**
     * Builds a {@code userId -> VERIFIED|UNVERIFIED} map for the supplied holders. A holder is
     * verified only when an independent assignment row exists for its user id
     * ({@code actor_user_id != resource_id}); no row, or a self-assigned row, stays unverified.
     */
    public Map<String, String> provenanceFor(Collection<Long> userIds) {
        Map<String, String> provenance = new HashMap<>();
        if (userIds == null) {
            return provenance;
        }
        List<String> resourceIds = userIds.stream()
                .filter(java.util.Objects::nonNull)
                .map(String::valueOf)
                .distinct()
                .toList();
        resourceIds.forEach(id -> provenance.put(id, UNVERIFIED));
        if (resourceIds.isEmpty()) {
            return provenance;
        }
        for (AuditLogEntity row : auditLogRepository.findByActionAndResourceIdIn(ACTION, resourceIds)) {
            if (row.getResourceId() == null) continue;
            boolean independent = row.getActorUserId() != null
                    && !String.valueOf(row.getActorUserId()).equals(row.getResourceId());
            if (independent) {
                provenance.put(row.getResourceId(), VERIFIED);
            }
        }
        return provenance;
    }

    /** Query-level audit filters used by the review endpoint; applied before pagination. */
    public Page<AuditLogEntity> search(String action, Long actorUserId, Long targetUserId,
                                       String correlationId, Pageable pageable) {
        return auditLogRepository.search(
                blankToNull(action),
                actorUserId,
                targetUserId == null ? null : String.valueOf(targetUserId),
                targetUserId == null ? null : "USER",
                blankToNull(correlationId),
                pageable);
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
