package com.mikkytrionze.elder.application.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class ElderCreatedEvent {
    private Long userId;
    private Long elderId;
    private Long memberId;

    @Builder.Default
    private Boolean activate = false;
}
