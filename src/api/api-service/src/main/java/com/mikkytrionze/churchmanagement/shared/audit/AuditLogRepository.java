package com.mikkytrionze.churchmanagement.shared.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLogEntity, String> {

    Page<AuditLogEntity> findByActionContainingIgnoreCase(String action, Pageable pageable);

    /**
     * Query-level audit filters for the provenance/security review. Every argument is optional
     * and every predicate runs in the database before pagination.
     */
    @Query("""
            SELECT a FROM AuditLogEntity a
            WHERE (:action IS NULL OR LOWER(a.action) = LOWER(:action))
              AND (:actorUserId IS NULL OR a.actorUserId = :actorUserId)
              AND (:targetUserId IS NULL OR a.resourceId = :targetUserId)
              AND (:targetResourceType IS NULL OR a.resourceType = :targetResourceType)
              AND (:correlationId IS NULL OR a.correlationId = :correlationId)
            """)
    Page<AuditLogEntity> search(@Param("action") String action,
                                @Param("actorUserId") Long actorUserId,
                                @Param("targetUserId") String targetUserId,
                                @Param("targetResourceType") String targetResourceType,
                                @Param("correlationId") String correlationId,
                                Pageable pageable);

    List<AuditLogEntity> findByActionAndResourceIdIn(String action, Collection<String> resourceIds);
}
