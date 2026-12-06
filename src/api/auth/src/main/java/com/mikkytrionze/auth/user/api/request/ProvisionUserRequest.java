package com.mikkytrionze.auth.user.api.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Typed form of the {@code POST /api/v1/users} body (HYG-CONV-010).
 * Every property stays nullable to preserve the current leniency exactly: an absent
 * {@code status} defaults to {@code ACTIVE} and absent {@code roles} take the
 * default-role path in {@code UserGovernanceService}. No bean constraints are declared
 * here on purpose: the service guards own the rejection rules and their exact
 * {@code ApiErrorResponse} shapes (a blank username yields {@code 400 VALIDATION_ERROR}
 * with message {@code username is required}, not a {@code fieldErrors} list). Adding
 * boundary rejections would change the error shape and is forbidden by FR-010.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class ProvisionUserRequest {
    private String username;
    private String password;
    private String status;
    private List<String> roles;
}
