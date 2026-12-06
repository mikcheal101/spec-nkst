package com.mikkytrionze.churchmanagement.church.api.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Typed replacement for the raw {@code List<Map<String, Object>>} church-scope listing
 * (HYG-CONV-006). JSON keys ({@code id, userId, churchId, churchName}) match the previous
 * map keys exactly, so the wire shape is unchanged.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class UserChurchScopeResponse {

    private Long id;
    private Long userId;
    private Long churchId;
    private String churchName;
}
