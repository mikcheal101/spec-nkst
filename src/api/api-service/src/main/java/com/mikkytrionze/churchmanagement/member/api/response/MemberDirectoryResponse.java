package com.mikkytrionze.churchmanagement.member.api.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Safe read-only identity/contact projection for a member record. Account linkage, role,
 * administration, baptism, and credential fields are deliberately absent.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class MemberDirectoryResponse {
    private Long id;
    private String firstName;
    private String middleName;
    private String lastName;
    private String gender;
    private String address;
    private String tel;
    private String emailAddress;
    private DirectoryChurch church;
    private boolean readOnly;
}
