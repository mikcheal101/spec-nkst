package com.mikkytrionze.churchmanagement.churchAdmin.infrastructure.messaging.kafka;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.churchAdmin.application.dto.ChurchAdminUpdatedEvent;
import com.mikkytrionze.churchmanagement.shared.exception.KafkaMessagingException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ChurchAdminEventPublisherImplTest {

    @Mock
    private KafkaTemplate<String, Object> kafkaTemplate;

    private ChurchAdminEventPublisherImpl publisher;

    @BeforeEach
    void setUp() {
        publisher = new ChurchAdminEventPublisherImpl(kafkaTemplate);
        ReflectionTestUtils.setField(publisher, "churchAdminUpdatedEventTopic", "church-admin-updated-topic");
    }

    @Test
    void shouldPublishEvent_whenMemberIdPresentAndBrokerAcknowledges() throws Exception {
        ChurchAdminUpdatedEvent event = event();
        CompletableFuture<SendResult<String, Object>> ack = acknowledge(event);

        publisher.publishChurchAdminUpdated(event);

        verify(kafkaTemplate).send("church-admin-updated-topic", "100", event);
        verify(ack).get(5L, TimeUnit.SECONDS);
    }

    @Test
    void shouldNotPublish_whenMemberIdIsNull() {
        ChurchAdminUpdatedEvent event = ChurchAdminUpdatedEvent.builder()
                .activate(true)
                .churchId(5L)
                .build();

        publisher.publishChurchAdminUpdated(event);

        verifyNoInteractions(kafkaTemplate);
    }

    @Test
    void shouldThrowKafkaMessagingException_whenSendThrowsSynchronously() {
        ChurchAdminUpdatedEvent event = event();
        when(kafkaTemplate.send(eq("church-admin-updated-topic"), eq("100"), eq(event)))
                .thenThrow(new RuntimeException("kafka is down"));

        KafkaMessagingException ex = assertThrows(KafkaMessagingException.class,
                () -> publisher.publishChurchAdminUpdated(event));

        assertEquals("kafka is down", ex.getCause().getMessage());
    }

    @Test
    void shouldThrowKafkaMessagingException_whenBrokerAcknowledgementFails() throws Exception {
        ChurchAdminUpdatedEvent event = event();
        CompletableFuture<SendResult<String, Object>> ack = acknowledge(event);
        RuntimeException rejection = new RuntimeException("broker rejected the record");
        doThrow(new ExecutionException(rejection)).when(ack).get(5L, TimeUnit.SECONDS);

        KafkaMessagingException ex = assertThrows(KafkaMessagingException.class,
                () -> publisher.publishChurchAdminUpdated(event));

        assertSame(rejection, ex.getCause());
        verify(ack).get(5L, TimeUnit.SECONDS);
    }

    @Test
    void shouldThrowKafkaMessagingException_whenBrokerAcknowledgementTimesOut() throws Exception {
        ChurchAdminUpdatedEvent event = event();
        CompletableFuture<SendResult<String, Object>> ack = acknowledge(event);
        doThrow(new TimeoutException("broker ack timed out")).when(ack).get(5L, TimeUnit.SECONDS);

        KafkaMessagingException ex = assertThrows(KafkaMessagingException.class,
                () -> publisher.publishChurchAdminUpdated(event));

        assertInstanceOf(TimeoutException.class, ex.getCause());
        verify(ack).get(5L, TimeUnit.SECONDS);
    }

    @Test
    void shouldRestoreInterruptFlagAndThrowKafkaMessagingException_whenInterrupted() throws Exception {
        ChurchAdminUpdatedEvent event = event();
        CompletableFuture<SendResult<String, Object>> ack = acknowledge(event);
        doThrow(new InterruptedException("interrupted while awaiting ack"))
                .when(ack).get(5L, TimeUnit.SECONDS);
        try {
            KafkaMessagingException ex = assertThrows(KafkaMessagingException.class,
                    () -> publisher.publishChurchAdminUpdated(event));

            assertInstanceOf(InterruptedException.class, ex.getCause());
            assertTrue(Thread.currentThread().isInterrupted(), "Interrupt flag must be restored");
        } finally {
            Thread.interrupted();
        }
    }

    private ChurchAdminUpdatedEvent event() {
        return ChurchAdminUpdatedEvent.builder()
                .eventId("55")
                .activate(true)
                .churchId(5L)
                .memberId(100L)
                .build();
    }

    @SuppressWarnings("unchecked")
    private CompletableFuture<SendResult<String, Object>> acknowledge(ChurchAdminUpdatedEvent event) {
        CompletableFuture<SendResult<String, Object>> ack = mock(CompletableFuture.class);
        when(kafkaTemplate.send(eq("church-admin-updated-topic"), eq("100"), eq(event)))
                .thenReturn(ack);
        return ack;
    }
}
