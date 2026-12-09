package com.mikkytrionze.churchmanagement.member.api.request;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Communicant-approval body. Only an explicit approval moves a Standard
 * Member to Verified Communicant. A rejection is a validation failure.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class CommunicantApprovalRequest {

    @NotNull(message = "Expected version is required!")
    private Long expectedVersion;

    private Boolean approved;

    @AssertTrue(message = "Approval must be explicit!")
    public boolean isApproved() {
        return Boolean.TRUE.equals(approved);
    }
}
