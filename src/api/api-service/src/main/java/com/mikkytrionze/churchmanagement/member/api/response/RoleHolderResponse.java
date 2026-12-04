package com.mikkytrionze.churchmanagement.member.api.response;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * Management member row for a deacon/elder list, extended with the local audit-provenance
 * marker. The marker is advisory: it never changes the row's scope or permission.
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class RoleHolderResponse extends MemberResponse {

    private String roleAuditProvenance;

    public static RoleHolderResponse from(MemberResponse source, String roleAuditProvenance) {
        RoleHolderResponse response = new RoleHolderResponse();
        response.setId(source.getId());
        response.setUserId(source.getUserId());
        response.setTel(source.getTel());
        response.setFirstName(source.getFirstName());
        response.setMiddleName(source.getMiddleName());
        response.setLastName(source.getLastName());
        response.setGender(source.getGender());
        response.setEmailAddress(source.getEmailAddress());
        response.setBaptised(source.isBaptised());
        response.setChurch(source.getChurch());
        response.setAdmin(source.isAdmin());
        response.setAddress(source.getAddress());
        response.setBaptismRecord(source.getBaptismRecord());
        response.setRoleAuditProvenance(roleAuditProvenance);
        return response;
    }
}
