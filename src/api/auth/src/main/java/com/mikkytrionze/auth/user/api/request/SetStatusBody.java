package com.mikkytrionze.auth.user.api.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Typed form of the {@code PATCH /api/v1/users/{id}/status} body (HYG-CONV-010).
 * {@code status} stays a plain string: the controller parses it explicitly and maps an
 * invalid value to the current {@code 500 INTERNAL_ERROR} shape (see the controller).
 * Normalizing invalid values to {@code 400} needs an owner-approved contract decision
 * and is recorded as a follow-up, not made here (FR-010).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class SetStatusBody {
    private String status;
    private String stepUpToken;
}
