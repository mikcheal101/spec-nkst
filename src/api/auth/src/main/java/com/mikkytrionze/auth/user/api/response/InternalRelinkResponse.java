package com.mikkytrionze.auth.user.api.response;

public record InternalRelinkResponse(
        Long userId,
        Long memberId,
        boolean linked,
        boolean replayed
) {
}
