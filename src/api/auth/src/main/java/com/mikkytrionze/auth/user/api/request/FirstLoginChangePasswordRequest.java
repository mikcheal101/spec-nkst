package com.mikkytrionze.auth.user.api.request;

import jakarta.validation.constraints.NotBlank;

/** Mandatory first-login rotation. Step-up is deliberately not accepted or required. */
public record FirstLoginChangePasswordRequest(
        @NotBlank String currentPassword,
        @NotBlank String newPassword,
        @NotBlank String confirmPassword
) {
}
