package com.mikkytrionze.churchmanagement.churchAdmin.domain.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
@Entity @Table(name = "subchurch_admin_assignment_audit")
public class SubChurchAdminAssignmentAudit {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "assignment_id") private Long assignmentId;
    @Column(name = "church_id", nullable = false) private Long churchId;
    @Column(name = "actor_user_id") private Long actorUserId;
    @Column(name = "actor_identifier", length = 255) private String actorIdentifier;
    @Column(name = "assignee_user_id") private Long assigneeUserId;
    @Column(name = "action_type", nullable = false, length = 32) private String actionType;
    @Column(nullable = false, length = 32) private String outcome;
    @Column(name = "reason_code", length = 128) private String reasonCode;
    @Column(name = "correlation_id", length = 128) private String correlationId;
    @Column(columnDefinition = "TEXT") private String details;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @PrePersist void onCreate() { if (createdAt == null) createdAt = Instant.now(); }
}
