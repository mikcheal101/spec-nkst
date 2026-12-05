package com.mikkytrionze.auth.common.domain.repository;

import com.mikkytrionze.auth.common.domain.model.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuditLogRepository extends JpaRepository<AuditLog, String> {

    /**
     * Query-level governance/audit review. Every filter is applied in the database before
     * pagination; no page is fetched and then filtered in memory.
     */
    @Query("""
            SELECT a FROM AuditLog a
            WHERE (:action IS NULL OR LOWER(a.action) = LOWER(:action))
              AND (:actorUsername IS NULL OR LOWER(a.actorUsername) = LOWER(:actorUsername))
              AND (:actorUserId IS NULL OR a.actorUserId = :actorUserId)
              AND (:targetUserId IS NULL OR a.resourceId = :targetUserId)
              AND (:targetResourceType IS NULL OR a.resourceType = :targetResourceType)
              AND (:correlationId IS NULL OR a.correlationId = :correlationId)
            """)
    Page<AuditLog> search(@Param("action") String action,
                          @Param("actorUsername") String actorUsername,
                          @Param("actorUserId") Long actorUserId,
                          @Param("targetUserId") String targetUserId,
                          @Param("targetResourceType") String targetResourceType,
                          @Param("correlationId") String correlationId,
                          Pageable pageable);
}
