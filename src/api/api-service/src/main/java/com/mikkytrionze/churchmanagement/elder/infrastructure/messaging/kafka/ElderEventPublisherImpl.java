package com.mikkytrionze.churchmanagement.elder.infrastructure.messaging.kafka;

import com.mikkytrionze.elder.application.dto.ElderCreatedEvent;
import com.mikkytrionze.churchmanagement.elder.domain.gateway.ElderEventPublisher;
import com.mikkytrionze.churchmanagement.shared.messaging.kafka.KafkaPublishSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class ElderEventPublisherImpl implements ElderEventPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Value("${spring.kafka.topic.elder-created}")
    private String elderCreatedTopic;

    @Override
    public void publishElderCreated(ElderCreatedEvent event) {
        KafkaPublishSupport.publishOrderedEvent(kafkaTemplate, elderCreatedTopic,
                String.valueOf(event.getMemberId()), event, "ElderCreatedEvent", log);
    }
}
