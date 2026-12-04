package com.mikkytrionze.member.application.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Published after a member is deleted so auth can offboard the linked login. {@code userId} is
 * the linked account when known; auth also resolves the link by {@code memberId} for members
 * that were deleted before a link was recorded.
 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class MemberDeletedEvent {
    private Long memberId;
    /** Immutable outbox event id; the consumer's dedup primary key. */
    private String eventId;
    private Long userId;
    private String username;
}
