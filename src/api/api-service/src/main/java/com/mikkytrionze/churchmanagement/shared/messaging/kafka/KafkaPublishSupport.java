package com.mikkytrionze.churchmanagement.shared.messaging.kafka;

import com.mikkytrionze.churchmanagement.shared.exception.KafkaMessagingException;
import org.slf4j.Logger;
import org.springframework.kafka.core.KafkaTemplate;

/**
 * Single shared publish path for ordered member-keyed role events (HYG-DEAD-005).
 * Covers the deacon/elder publisher pair, which was verified line-identical modulo topic,
 * event type, and log strings. The member publisher (which throws {@code RuntimeException}
 * with its own messages) and the church-admin publisher (which waits for broker
 * acknowledgement) keep their own paths; unifying them would change failure semantics.
 */
public final class KafkaPublishSupport {

    private KafkaPublishSupport() {}

    public static void publishOrderedEvent(KafkaTemplate<String, Object> kafkaTemplate, String topic,
                                           String key, Object event, String eventLabel, Logger log) {
        log.info("Publishing {} for member ID: {} to topic: {}", eventLabel, key, topic);
        try {
            // Publishing with the memberId as the key to ensure event ordering
            kafkaTemplate.send(topic, key, event);
            log.debug("Successfully published {}.", eventLabel);
        } catch (Exception e) {
            log.error("Failed to publish {} for member ID: {}", eventLabel, key, e);
            throw new KafkaMessagingException(e);
        }
    }
}
