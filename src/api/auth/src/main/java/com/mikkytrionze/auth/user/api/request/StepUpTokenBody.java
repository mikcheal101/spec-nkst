package com.mikkytrionze.auth.user.api.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Typed form of the optional governance bodies that carry only a step-up token
 * (HYG-CONV-010): credential reset, role assign, role revoke. The property stays
 * nullable and the body stays optional ({@code required = false}) so an absent token
 * reaches the step-up guard exactly as before.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class StepUpTokenBody {
    private String stepUpToken;
}
