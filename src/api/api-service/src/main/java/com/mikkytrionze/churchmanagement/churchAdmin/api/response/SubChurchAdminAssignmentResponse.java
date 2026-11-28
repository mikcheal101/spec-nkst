package com.mikkytrionze.churchmanagement.churchAdmin.api.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SubChurchAdminAssignmentResponse {
    private Long assignmentId;
    private Long churchId;
    private Long assigneeUserId;
    private Long assigneeMemberId;
    private String status;
    private String scopeType;
    private boolean scopeIncludesDescendants;
    private Long assignedBy;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant removedAt;
}
