package com.mikkytrionze.auth.user.api.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record InternalRelinkRequest(
        @NotNull Long memberId,
        @NotBlank String username
) {
}
