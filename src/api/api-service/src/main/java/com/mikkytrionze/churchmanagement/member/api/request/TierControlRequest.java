package com.mikkytrionze.churchmanagement.member.api.request;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Tier-control body for suspend, revoke, reinstate, and re-invite. The
 * reason is required for suspend and revoke and fails with VALIDATION_ERROR
 * when blank, like the generic transition contract. No default applies.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class TierControlRequest {

    @NotNull(message = "Expected version is required!")
    private Long expectedVersion;

    private String reason;
}
