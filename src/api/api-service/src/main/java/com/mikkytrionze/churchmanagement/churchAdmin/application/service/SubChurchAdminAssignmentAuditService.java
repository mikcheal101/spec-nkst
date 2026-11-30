package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignmentAudit;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentAuditRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persists sub-church administrator assignment audit records with outcome-aware
 * transaction propagation. Success audits belong to the mutation transaction, so
 * a rolled-back mutation leaves no success record. Failure audits are committed
 * independently so denied or conflicted attempts remain durable.
 */
@Service
public class SubChurchAdminAssignmentAuditService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper().findAndRegisterModules();

    private final SubChurchAdminAssignmentAuditRepository assignmentAuditRepository;

    public SubChurchAdminAssignmentAuditService(SubChurchAdminAssignmentAuditRepository assignmentAuditRepository) {
        this.assignmentAuditRepository = assignmentAuditRepository;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void recordSuccess(AssignmentAudit audit) {
        save(audit);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailure(AssignmentAudit audit) {
        save(audit);
    }

    private void save(AssignmentAudit audit) {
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
                .details(serializeDetails(audit.reason()))
                .createdAt(Instant.now())
                .build());
    }

    private String serializeDetails(String reason) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("reason", reason);
        try {
            return OBJECT_MAPPER.writeValueAsString(details);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Unable to serialize assignment audit details", ex);
        }
    }

    public record AssignmentAudit(Long churchId, Long assigneeUserId, Long assignmentId, String action,
                                  String outcome, String reasonCode, String reason, Long actorUserId,
                                  String correlationId) {
    }
}
