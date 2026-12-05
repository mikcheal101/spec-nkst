package com.mikkytrionze.churchmanagement.member.api.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Safe read-only projection for an administrator account that has no linked member row.
 * Identity fields come from the service-token-guarded auth directory lookup; church
 * affiliation comes from an active assignment or an explicit user-church scope.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class AccountDirectoryResponse {
    private Long userId;
    private String username;
    private String fullName;
    private String email;
    private String phoneNumber;
    private DirectoryChurch church;
    private boolean readOnly;
}
