package com.mikkytrionze.member.application.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class MemberCreatedEvent {
    private Long memberId;
    /** Immutable outbox event id; the consumer's dedup primary key. */
    private String eventId;
    private String username;
    private String password;
    private List<String> roles;
}
