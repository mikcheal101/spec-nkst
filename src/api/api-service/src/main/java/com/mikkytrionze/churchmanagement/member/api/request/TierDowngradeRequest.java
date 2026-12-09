package com.mikkytrionze.churchmanagement.member.api.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Tier-downgrade body. The target tier names STANDARD_MEMBER or GUEST in
 * either enum or display spelling. The reason is required; blank reasons
 * fail with VALIDATION_ERROR like the generic transition contract.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class TierDowngradeRequest {

    @NotNull(message = "Expected version is required!")
    private Long expectedVersion;

    @NotBlank(message = "Target tier is required!")
    private String targetTier;

    private String reason;
}
