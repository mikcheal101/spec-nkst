package com.mikkytrionze.churchmanagement.churchAdmin.infrastructure.messaging.kafka;

import com.mikkytrionze.churchAdmin.application.dto.ChurchAdminUpdatedEvent;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.gateway.ChurchAdminEventPublisher;
import com.mikkytrionze.churchmanagement.shared.exception.KafkaMessagingException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChurchAdminEventPublisherImpl implements ChurchAdminEventPublisher {

    private static final long ACK_TIMEOUT_SECONDS = 5L;

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Value("${spring.kafka.topic.church-admin-updated}")
    private String churchAdminUpdatedEventTopic;

    @Override
    public void publishChurchAdminUpdated(ChurchAdminUpdatedEvent churchAdminUpdatedEvent) {
        log.info("Infrastructure: Publishing ChurchAdminUpdatedEvent to kafka. Member ID: {}",
                churchAdminUpdatedEvent.getMemberId());

        if (churchAdminUpdatedEvent.getMemberId() == null) {
            log.warn("Infrastructure: Skipping publish — memberId is null");
            return;
        }

        try {
            CompletableFuture<SendResult<String, Object>> ack = kafkaTemplate.send(
                    churchAdminUpdatedEventTopic,
                    churchAdminUpdatedEvent.getMemberId().toString(),
                    churchAdminUpdatedEvent);
            // A successful send() only means the record was buffered locally. Wait for the
            // broker acknowledgement so the outbox can distinguish delivered from failed.
            ack.get(ACK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            log.info("Infrastructure: Event acknowledged by kafka!");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("Infrastructure: Interrupted while waiting for kafka acknowledgement", e);
            throw new KafkaMessagingException(e);
        } catch (ExecutionException e) {
            log.error("Infrastructure: Broker rejected the church-admin event", e);
            throw new KafkaMessagingException(e.getCause() == null ? e : e.getCause());
        } catch (TimeoutException e) {
            log.error("Infrastructure: Timed out waiting for kafka acknowledgement", e);
            throw new KafkaMessagingException(e);
        } catch (RuntimeException e) {
            log.error("Infrastructure: Failed to publish event to kafka", e);
            throw new KafkaMessagingException(e);
        }
    }
}
