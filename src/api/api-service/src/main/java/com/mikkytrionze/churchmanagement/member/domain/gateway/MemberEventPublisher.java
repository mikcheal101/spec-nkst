package com.mikkytrionze.churchmanagement.member.domain.gateway;

import com.mikkytrionze.member.application.dto.MemberCreatedEvent;
import com.mikkytrionze.member.application.dto.MemberDeletedEvent;
/**
 * Gateway interface for publishing domain events related to members.
 * This abstraction decouples the member domain logic from the underlying
 * event infrastructure (e.g., Kafka, RabbitMQ, or Spring Application Events).
 */
public interface MemberEventPublisher {

    /**
     * Publishes an event triggered when a new member is successfully created in the system.
     *
     * @param memberCreatedEvent the event object containing details of the newly created member
     */
    void publishMemberCreated(MemberCreatedEvent memberCreatedEvent);

    /**
     * Publishes an event that tells auth to offboard the account linked to a deleted member.
     *
     * @param memberDeletedEvent the deleted member and, when known, its linked user id
     */
    void publishMemberDeleted(MemberDeletedEvent memberDeletedEvent);

    /**
     * Publishes a tier-change event after the tier mutation commits.
     *
     * @param event the tier change with before and after tiers plus version
     */
    void publishTierChanged(
            com.mikkytrionze.churchmanagement.member.tier.MemberTierChangedEvent event);
}
