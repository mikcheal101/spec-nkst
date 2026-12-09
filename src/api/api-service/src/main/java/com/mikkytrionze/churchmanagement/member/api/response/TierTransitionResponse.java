package com.mikkytrionze.churchmanagement.member.api.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Tier transition success body from the tier-transitions contract.
 * Identifiers serialize as strings.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class TierTransitionResponse {

    private String memberId;
    private String churchId;
    private String beforeTier;
    private String afterTier;
    private Long version;
    private String correlationId;
}
