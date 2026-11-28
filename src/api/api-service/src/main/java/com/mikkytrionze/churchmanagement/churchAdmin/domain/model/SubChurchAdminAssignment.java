package com.mikkytrionze.churchmanagement.churchAdmin.domain.model;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.shared.domain.Auditable;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.SQLRestriction;

import java.time.Instant;

@Getter
@Setter
@Entity
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder(toBuilder = true)
@Table(name = "subchurch_admin_assignments")
@SQLRestriction("deleted = false")
public class SubChurchAdminAssignment extends Auditable {

    public enum Status { ACTIVE, REMOVED, SUPERSEDED }
    public enum ActionType { ASSIGN, CHANGE, REASSIGN, REMOVE }

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "church_id", nullable = false)
    private Church church;

    @Column(name = "assignee_user_id", nullable = false)
    private Long assigneeUserId;

    @Column(name = "assignee_member_id")
    private Long assigneeMemberId;

    @Column(name = "assigned_by_user_id")
    private Long assignedByUserId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private Status status = Status.ACTIVE;

    @Column(name = "scope_type", nullable = false)
    @Builder.Default
    private String scopeType = "SUB_CHURCH_HIERARCHY";

    @Enumerated(EnumType.STRING)
    @Column(name = "action_type", nullable = false)
    private ActionType actionType;

    @Column(length = 512)
    private String reason;

    @Column(name = "correlation_id", length = 128)
    private String correlationId;

    @Column(name = "removed_at")
    private Instant removedAt;
}
