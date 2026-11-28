package com.mikkytrionze.churchmanagement.church.application.service;

import com.mikkytrionze.churchmanagement.shared.audit.AuditLogEntity;
import com.mikkytrionze.churchmanagement.shared.audit.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persists sub-church creation audit records independently from the business
 * transaction so denial/conflict attempts remain auditable after rollback.
 */
@Service
@RequiredArgsConstructor
public class ChurchCreateAuditService {

    private final AuditLogRepository auditLogRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(ChurchCreateAudit audit) {
        auditLogRepository.save(AuditLogEntity.builder()
                .id(java.util.UUID.randomUUID().toString())
                .occurredAt(java.time.Instant.now())
                .actorUserId(audit.actorUserId())
                .actorUsername(audit.actorUserId() == null ? "unknown" : String.valueOf(audit.actorUserId()))
                .action("SUBCHURCH_CREATE")
                .resourceType("CHURCH")
                .resourceId(audit.churchId() == null
                        ? (audit.parentChurchId() == null ? null : String.valueOf(audit.parentChurchId()))
                        : String.valueOf(audit.churchId()))
                .outcome(audit.outcome())
                .reasonCode(audit.reasonCode())
                .correlationId(audit.correlationId())
                .afterJson(audit.parentChurchId() == null ? null : "{\"parentChurchId\":" + audit.parentChurchId() + "}")
                .build());
    }

    public record ChurchCreateAudit(Long churchId, Long parentChurchId, String outcome,
                                    String reasonCode, Long actorUserId, String correlationId) {
    }
}
