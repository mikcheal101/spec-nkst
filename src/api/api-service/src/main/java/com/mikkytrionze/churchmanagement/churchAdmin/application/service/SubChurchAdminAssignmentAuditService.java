package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignmentAudit;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentAuditRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Persists sub-church administrator assignment audit records independently from
 * the lifecycle mutation transaction, so denied/conflict attempts are durable.
 */
@Service
@RequiredArgsConstructor
public class SubChurchAdminAssignmentAuditService {

    private final SubChurchAdminAssignmentAuditRepository assignmentAuditRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(AssignmentAudit audit) {
        assignmentAuditRepository.save(SubChurchAdminAssignmentAudit.builder()
                .assignmentId(audit.assignmentId())
                .churchId(audit.churchId())
                .actorUserId(audit.actorUserId())
                .actorIdentifier(audit.actorUserId() == null ? "unknown" : String.valueOf(audit.actorUserId()))
                .assigneeUserId(audit.assigneeUserId())
                .actionType(audit.action())
                .outcome(audit.outcome())
                .reasonCode(audit.reasonCode())
                .correlationId(audit.correlationId())
                .details("{\"reason\":" + jsonString(audit.reason()) + "}")
                .createdAt(Instant.now())
                .build());
    }

    private static String jsonString(String value) {
        if (value == null) return "null";
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    public record AssignmentAudit(Long churchId, Long assigneeUserId, Long assignmentId, String action,
                                  String outcome, String reasonCode, String reason, Long actorUserId,
                                  String correlationId) {
    }
}
