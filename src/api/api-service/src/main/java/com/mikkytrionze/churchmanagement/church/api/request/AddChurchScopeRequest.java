package com.mikkytrionze.churchmanagement.church.api.request;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Typed replacement for the raw {@code Map<String, Long>} church-scope assignment body (HYG-CONV-006). */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class AddChurchScopeRequest {

    @NotNull(message = "Church ID is required!")
    private Long churchId;
}
