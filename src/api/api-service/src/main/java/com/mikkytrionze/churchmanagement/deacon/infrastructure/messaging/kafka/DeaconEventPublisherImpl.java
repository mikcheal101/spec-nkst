package com.mikkytrionze.churchmanagement.deacon.infrastructure.messaging.kafka;

import com.mikkytrionze.deacon.application.dto.DeaconCreatedEvent;
import com.mikkytrionze.churchmanagement.deacon.domain.gateway.DeaconEventPublisher;
import com.mikkytrionze.churchmanagement.shared.messaging.kafka.KafkaPublishSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class DeaconEventPublisherImpl implements DeaconEventPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Value("${spring.kafka.topic.deacon-created}")
    private String deaconCreatedTopic;

    @Override
    public void publishDeaconCreated(DeaconCreatedEvent event) {
        KafkaPublishSupport.publishOrderedEvent(kafkaTemplate, deaconCreatedTopic,
                String.valueOf(event.getMemberId()), event, "DeaconCreatedEvent", log);
    }
}
