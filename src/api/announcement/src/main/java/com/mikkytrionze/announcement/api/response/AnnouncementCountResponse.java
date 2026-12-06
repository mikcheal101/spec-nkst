package com.mikkytrionze.announcement.api.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Typed envelope for the announcement count endpoint. The JSON wire shape is
 * identical to the previous map form: {@code {"count": N}}.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class AnnouncementCountResponse {
    private Long count;
}
