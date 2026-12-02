package com.mikkytrionze.churchAdmin.application.dto;

import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class ChurchAdminUpdatedEvent {

    /** Outbox row id; lets the consumer discard replays of the same role-change event. */
    private String eventId;
    private Long memberId;
    private Long churchId;

    private Boolean activate = false;

    public ChurchAdminUpdatedEvent(Long memberId, Long churchId, Boolean activate) {
        this(null, memberId, churchId, activate);
    }

    @Builder(toBuilder = true)
    public ChurchAdminUpdatedEvent(String eventId, Long memberId, Long churchId, Boolean activate) {
        this.eventId = eventId;
        this.memberId = memberId;
        this.churchId = churchId;
        this.activate = activate == null ? false : activate;
    }
}
