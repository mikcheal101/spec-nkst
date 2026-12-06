package com.mikkytrionze.auth.user.api.response;

import java.util.List;
import java.util.Set;

/**
 * Typed form of the {@code GET /api/v1/me/permissions} response body (HYG-CONV-013).
 * The JSON shape is identical to the previous map: {@code userId} (string),
 * {@code permissionEpoch} (number), {@code roles} (array), {@code permissions} (array).
 */
public record PermissionsResponse(String userId, long permissionEpoch, List<String> roles, Set<String> permissions) {
}
