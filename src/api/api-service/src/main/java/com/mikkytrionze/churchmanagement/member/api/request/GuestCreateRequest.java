package com.mikkytrionze.churchmanagement.member.api.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Guest invite body. Only a church admin or clerk of the church may call.
 * There is no public self-registration.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class GuestCreateRequest {

    @NotBlank(message = "Telephone number is required!")
    private String tel;

    @NotBlank(message = "First Name is required!")
    private String firstName;

    @NotBlank(message = "Last Name is required!")
    private String lastName;

    @NotNull(message = "MEMBER_CHURCH_REQUIRED")
    private Long churchId;
}
