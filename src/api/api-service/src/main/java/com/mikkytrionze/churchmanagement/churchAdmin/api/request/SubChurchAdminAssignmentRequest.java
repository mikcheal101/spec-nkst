package com.mikkytrionze.churchmanagement.churchAdmin.api.request;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class SubChurchAdminAssignmentRequest {
    @NotNull(message = "assigneeUserId is required")
    private Long assigneeUserId;
    private String reason;
}
