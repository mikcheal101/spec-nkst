package com.mikkytrionze.churchmanagement.member.api.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Caller tier read. The tier is re-checked from authoritative server-side
 * data on every call. Token tier claims are never honored.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class MeTierResponse {

    private Long memberId;
    private Long churchId;
    private String tier;
    private boolean suspended;
    private Long version;
}
