package com.mikkytrionze.auth.common.infrastructure.messaging.kafka;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.mikkytrionze.auth.common.application.service.KafkaEventHandler;
import com.mikkytrionze.churchAdmin.application.dto.ChurchAdminUpdatedEvent;
import com.mikkytrionze.deacon.application.dto.DeaconCreatedEvent;
import com.mikkytrionze.elder.application.dto.ElderCreatedEvent;
import com.mikkytrionze.member.application.dto.MemberCreatedEvent;
import com.mikkytrionze.member.application.dto.MemberDeletedEvent;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
public class KafkaEventConsumer {

    private final KafkaEventHandler kafkaEventHandler;

    @KafkaListener(topics = "${spring.kafka.topic.member-created}", groupId = "${spring.kafka.consumer-group-id}")
    public void consumeMemberCreatedEvent(MemberCreatedEvent event) {
        // Idempotency event id plus member id only: the username, password, and roles
        // must never reach the log (HYG-US3-LEAK-006).
        log.info("Received member created event {} for member {}", event.getEventId(), event.getMemberId());
        kafkaEventHandler.handleEvent(event);
    }

    @KafkaListener(topics = "${spring.kafka.topic.member-deleted}", groupId = "${spring.kafka.consumer-group-id}")
    public void consumeMemberDeletedEvent(MemberDeletedEvent event) {
        // Event id plus member id only: the linked user id and username stay out of logs.
        log.info("Received member deleted event {} for member {}", event.getEventId(), event.getMemberId());
        kafkaEventHandler.handleEvent(event);
    }

    @KafkaListener(topics = "${spring.kafka.topic.church-admin-updated}", groupId = "${spring.kafka.consumer-group-id}")
    public void consumeChurchAdminUpdatedEvent(ChurchAdminUpdatedEvent event) {
        log.info("Received church admin updated event {} for member {}", event.getEventId(), event.getMemberId());
        kafkaEventHandler.handleEvent(event);
    }

    @KafkaListener(topics = "${spring.kafka.topic.elder-created}", groupId = "${spring.kafka.consumer-group-id}")
    public void consumeElderCreatedEvent(ElderCreatedEvent event) {
        // @Data events render the user-id/member-id/role triple via toString: log the
        // member id only (HYG-US3-LEAK-006).
        log.info("Received elder created event for member {}", event.getMemberId());
        kafkaEventHandler.handleEvent(event);
    }

    @KafkaListener(topics = "${spring.kafka.topic.deacon-created}", groupId = "${spring.kafka.consumer-group-id}")
    public void consumeDeaconCreatedEvent(DeaconCreatedEvent event) {
        log.info("Received deacon created event for member {}", event.getMemberId());
        kafkaEventHandler.handleEvent(event);
    }
}
