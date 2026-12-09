package com.mikkytrionze.churchmanagement.member.api.request;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Tier-upgrade body. The church resolves server-side from the member record.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class TierUpgradeRequest {

    @NotNull(message = "Expected version is required!")
    private Long expectedVersion;
}
