package com.mikkytrionze.churchmanagement.member.api.response;

import com.mikkytrionze.churchmanagement.church.application.dto.ChurchDTO;
import com.mikkytrionze.churchmanagement.member.application.dto.BaptismRecordDTO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * Additive create response. Every existing {@link MemberResponse} field is preserved so
 * legacy consumers keep working; the credential is present only when
 * {@code credentialStatus = ISSUED} and is never serialized by {@code toString()}.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class MemberCreateResponse {
    private Long id;
    private Long userId;
    private String tel;
    private String firstName;
    private String middleName;
    private String lastName;
    private String gender;
    private String emailAddress;
    private boolean isBaptised;
    private ChurchDTO church;
    private boolean isAdmin;
    private String address;
    private BaptismRecordDTO baptismRecord;

    private String credentialStatus;
    @ToString.Exclude
    private OneTimeCredential credential;
    private CredentialError credentialError;

    /** Classification tier for Guest invites. Null on legacy create paths. */
    private String tier;

    /** Optimistic-locking version for Guest invites. Null on legacy create paths. */
    private Long tierVersion;

    public static MemberCreateResponse from(MemberResponse member) {
        return MemberCreateResponse.builder()
                .id(member.getId())
                .userId(member.getUserId())
                .tel(member.getTel())
                .firstName(member.getFirstName())
                .middleName(member.getMiddleName())
                .lastName(member.getLastName())
                .gender(member.getGender())
                .emailAddress(member.getEmailAddress())
                .isBaptised(member.isBaptised())
                .church(member.getChurch())
                .isAdmin(member.isAdmin())
                .address(member.getAddress())
                .baptismRecord(member.getBaptismRecord())
                .build();
    }

    public record CredentialError(String code, String message) {
    }
}
