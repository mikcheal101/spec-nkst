package com.mikkytrionze.auth.user.api.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record InternalProvisionRequest(
        @NotNull Long memberId,
        @NotBlank String username,
        @NotEmpty List<String> roles
) {
}
