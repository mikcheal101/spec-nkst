package com.mikkytrionze.churchmanagement.member.infrastructure.messaging.kafka;

import com.mikkytrionze.member.application.dto.MemberCreatedEvent;
import com.mikkytrionze.member.application.dto.MemberDeletedEvent;
import com.mikkytrionze.churchmanagement.member.domain.gateway.MemberEventPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class MemberEventPublisherImpl implements MemberEventPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;
    @Value("${spring.kafka.topic.member-created}")
    private String memberCreatedTopic;

    @Value("${spring.kafka.topic.member-deleted}")
    private String memberDeletedTopic;

    @Override
    public void publishMemberCreated(MemberCreatedEvent memberCreatedEvent) {
        log.info("Infrastructure: Publishing MemberCreatedEvent to kafka. Member ID: {}", memberCreatedEvent.getMemberId());

        try {
            kafkaTemplate.send(memberCreatedTopic, memberCreatedEvent.getMemberId().toString(), memberCreatedEvent);
            log.info("Infrastructure: Event published successfully!");
        } catch (Exception e) {
            log.error("Infrastructure: Failed to publish event to kafka", e);
            throw new RuntimeException("messaging failed!", e);
        }
    }

    @Override
    public void publishMemberDeleted(MemberDeletedEvent memberDeletedEvent) {
        log.info("Infrastructure: Publishing MemberDeletedEvent to kafka. Member ID: {}",
                memberDeletedEvent.getMemberId());
        try {
            kafkaTemplate.send(memberDeletedTopic, memberDeletedEvent.getMemberId().toString(),
                    memberDeletedEvent);
        } catch (Exception e) {
            log.error("Infrastructure: Failed to publish member-deleted event to kafka", e);
            throw new RuntimeException("messaging failed!", e);
        }
    }
}
