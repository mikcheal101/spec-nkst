package com.mikkytrionze.churchmanagement.member.tier;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Tier-change domain event. Published through the transactional outbox only
 * after the tier mutation commits.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class MemberTierChangedEvent {

    private String eventId;
    private Long memberId;
    private Long churchId;
    private String beforeTier;
    private String afterTier;
    private Long version;
    private String correlationId;
    private Instant occurredAt;
}
