package com.mikkytrionze.auth.common.api.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Typed form of the {@code PUT /api/v1/system-configurations/{key}} body (HYG-CONV-011).
 * A blank {@code value} keeps yielding the identical {@code 400 VALIDATION_ERROR}
 * ({@code value is required}) via the explicit controller check, not via bean
 * constraints, so the error shape is unchanged (FR-010). {@code description} tracks
 * key presence explicitly so {@code {"description": null}} still clears the stored
 * value while an absent key keeps it — exactly matching the previous
 * {@code getOrDefault} semantics.
 */
public class SystemConfigUpsertRequest {
    private String value;
    private String description;
    private boolean descriptionPresent;

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }

    public String getDescription() {
        return description;
    }

    @JsonProperty("description")
    public void setDescription(String description) {
        this.description = description;
        this.descriptionPresent = true;
    }

    @JsonIgnore
    public boolean hasDescription() {
        return descriptionPresent;
    }
}
