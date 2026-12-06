package com.mikkytrionze.auth.user.api.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Typed form of the {@code PUT /api/v1/users/{id}/permissions} body (HYG-CONV-010).
 * {@code policyEnabled} is a string on purpose: the previous body read it with
 * {@code Boolean.parseBoolean(String.valueOf(body.getOrDefault("policyEnabled",
 * "false")))}, and a string field reproduces that coercion bit-for-bit for every JSON
 * input (booleans, numbers, strings, null, absent). A {@code Boolean} field would let
 * Jackson coerce numeric inputs differently and change behavior (FR-010).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class SetDirectPermissionsBody {
    private List<String> permissions;
    private String policyEnabled;
    private String stepUpToken;
}
