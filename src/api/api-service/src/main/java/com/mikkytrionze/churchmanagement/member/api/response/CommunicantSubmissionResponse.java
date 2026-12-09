package com.mikkytrionze.churchmanagement.member.api.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Communicant-submission receipt from {@code POST /api/v1/members/me/communicant-submission}.
 *
 * <p>A submission never changes the tier. It only records the member's intent to be
 * reviewed for Verified Communicant. {@code SUBMITTED} means the member's baptism and
 * communicant evidence is complete and ready for clerk review; {@code EVIDENCE_INCOMPLETE}
 * means the profile is missing or incomplete and the member must complete it first.
 * Identifiers serialize as strings.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class CommunicantSubmissionResponse {

    private String memberId;

    private String churchId;

    private String submissionStatus;

    private Long version;

    private String correlationId;
}
