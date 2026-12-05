package com.mikkytrionze.churchmanagement.member.api.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Minimal church affiliation for the read-only directory. Unlike the selector's
 * {@code ChurchSummary} it deliberately carries no parent-church or administration fields.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class DirectoryChurch {
    private Long id;
    private String name;
    private String address;
}
