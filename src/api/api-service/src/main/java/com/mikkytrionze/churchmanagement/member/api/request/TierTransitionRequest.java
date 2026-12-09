package com.mikkytrionze.churchmanagement.member.api.request;

import com.mikkytrionze.churchmanagement.member.domain.enums.TierOperation;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * Generic tier transition body from the tier-transitions contract.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class TierTransitionRequest {

    @NotNull(message = "Target member is required!")
    private Long targetMemberId;

    @NotNull(message = "MEMBER_CHURCH_REQUIRED")
    private Long churchId;

    @NotNull(message = "Operation is required!")
    private TierOperation operation;

    @NotNull(message = "Expected version is required!")
    private Long expectedVersion;

    private String reason;

    private Map<String, Object> evidence;
}
