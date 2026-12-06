package com.mikkytrionze.auth.user.api.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Typed form of the {@code POST /api/v1/auth/step-up} body (HYG-CONV-011).
 * {@code password} stays nullable without bean constraints: an absent password must
 * keep yielding {@code 401 AUTH_STEP_UP_INVALID}, not {@code 400 VALIDATION_ERROR}
 * (FR-010).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class StepUpRequest {
    private String password;
}
