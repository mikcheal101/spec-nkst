package com.mikkytrionze.deacon.application.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class DeaconCreatedEvent {
    private Long userId;
    private Long deaconId;
    private Long memberId;

    @Builder.Default
    private Boolean activate = false;
}
