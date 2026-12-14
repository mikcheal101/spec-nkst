package com.mikkytrionze.announcement.infrastructure.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.Getter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Writes one local audit row per announcement create outcome.
 * Forwarding to audit-ledger-service runs only after commit and never
 * rolls back the local row on remote failure.
 */
@Component
public class AnnouncementAuditWriter {

    private static final String ACTION = "ANNOUNCEMENT_CREATE";

    private static final Logger LOG = LoggerFactory.getLogger(AnnouncementAuditWriter.class);

    private static final ObjectMapper JSON = new ObjectMapper();

    private final EntityManager entities;

    private final ObjectProvider<LedgerForwarder> forwarders;

    public AnnouncementAuditWriter(EntityManager entities,
            ObjectProvider<LedgerForwarder> forwarders) {
        this.entities = Objects.requireNonNull(entities, "entities");
        this.forwarders = Objects.requireNonNull(forwarders, "forwarders");
    }

    public enum Outcome {
        CREATED,
        DUPLICATE,
        VALIDATION_FAILED
    }

    public record AuditCommand(Outcome outcome, Long announcementId, Long churchId, String actorId,
            List<String> actorRoles, String reasonCode, String correlationId) {
    }

    /** Local transactional audit row; doubles as the outbox payload store. */
    @Entity(name = "AnnouncementAuditRecord")
    @Table(name = "announcement_audit", indexes = {
            @Index(name = "idx_ann_audit_church", columnList = "church_id"),
            @Index(name = "idx_ann_audit_outcome", columnList = "outcome")})
    @Getter
    public static class AuditRecord {

        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;

        @Column(name = "announcement_id")
        private Long announcementId;

        @Column(name = "church_id", nullable = false)
        private Long churchId;

        @Column(name = "actor_id", nullable = false)
        private String actorId;

        @Column(name = "actor_roles", columnDefinition = "TEXT")
        private String actorRoles;

        @Column(name = "action", nullable = false)
        private String action;

        @Enumerated(EnumType.STRING)
        @Column(name = "outcome", nullable = false)
        private Outcome outcome;

        @Column(name = "reason_code")
        private String reasonCode;

        @Column(name = "correlation_id")
        private String correlationId;

        @Column(name = "occurred_at", nullable = false)
        private Instant occurredAt;

        protected AuditRecord() {
        }

        AuditRecord(Long announcementId, Long churchId, String actorId, String actorRoles,
                String action, Outcome outcome, String reasonCode, String correlationId,
                Instant occurredAt) {
            this.announcementId = announcementId;
            this.churchId = churchId;
            this.actorId = actorId;
            this.actorRoles = actorRoles;
            this.action = action;
            this.outcome = outcome;
            this.reasonCode = reasonCode;
            this.correlationId = correlationId;
            this.occurredAt = occurredAt;
        }
    }

    /** Post-commit delivery port; a later relay replays rows when absent. */
    public interface LedgerForwarder {
        void forward(AuditRecord record);
    }

    /** Persists one audit row in this transaction and forwards after commit. */
    public AuditRecord write(AuditCommand command) {
        Objects.requireNonNull(command, "command");
        Objects.requireNonNull(command.outcome(), "outcome");
        Objects.requireNonNull(command.churchId(), "churchId");
        AuditRecord record = toRecord(command);
        entities.persist(record);
        entities.flush();
        publishAfterCommit(record);
        return record;
    }

    /** Counts rows for one outcome; used to assert exact audit counts. */
    public long countByOutcome(Outcome outcome) {
        Objects.requireNonNull(outcome, "outcome");
        TypedQuery<Long> query = entities.createQuery("SELECT COUNT(r) FROM AnnouncementAuditRecord r WHERE r.outcome = :outcome", Long.class);
        query.setParameter("outcome", outcome);
        return query.getSingleResult();
    }

    private AuditRecord toRecord(AuditCommand command) {
        String actor = command.actorId() == null || command.actorId().isBlank() ? "unknown" : command.actorId().trim();
        String reason = command.reasonCode() == null || command.reasonCode().isBlank() ? defaultReason(command.outcome()) : command.reasonCode().trim();
        return new AuditRecord(command.announcementId(), command.churchId(), actor,
                serializeRoles(command.actorRoles()), ACTION, command.outcome(),
                reason, command.correlationId(), Instant.now());
    }

    private String defaultReason(Outcome outcome) {
        return switch (outcome) {
            case CREATED -> "ANNOUNCEMENT_CREATED";
            case DUPLICATE -> "IDEMPOTENT_DUPLICATE";
            case VALIDATION_FAILED -> "VALIDATION_FAILED";
        };
    }

    private String serializeRoles(List<String> roles) {
        try {
            return JSON.writeValueAsString(roles == null ? List.of() : roles);
        } catch (JacksonException failed) {
            throw new IllegalArgumentException("Actor roles cannot be serialized", failed);
        }
    }

    private void publishAfterCommit(AuditRecord record) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            LOG.warn("ANNOUNCEMENT_AUDIT_NO_TRANSACTION outcome={}", record.getOutcome());
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                deliver(record);
            }
        });
    }

    private void deliver(AuditRecord record) {
        LedgerForwarder forwarder = forwarders.getIfAvailable();
        if (forwarder == null) {
            LOG.info("ANNOUNCEMENT_AUDIT_OUTBOX_PENDING id={} outcome={}", record.getId(), record.getOutcome());
            return;
        }
        try {
            forwarder.forward(record);
        } catch (Exception failed) {
            LOG.warn("ANNOUNCEMENT_AUDIT_FORWARD_FAILED id={} outcome={}", record.getId(), record.getOutcome());
        }
    }
}
