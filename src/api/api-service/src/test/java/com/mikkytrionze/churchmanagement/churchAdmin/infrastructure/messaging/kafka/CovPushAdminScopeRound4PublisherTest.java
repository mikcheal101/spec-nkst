package com.mikkytrionze.churchmanagement.churchAdmin.infrastructure.messaging.kafka;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchAdmin.application.dto.ChurchAdminUpdatedEvent;
import com.mikkytrionze.churchmanagement.shared.exception.KafkaMessagingException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class CovPushAdminScopeRound4PublisherTest {

    @Mock
    private KafkaTemplate<String, Object> kafkaTemplate;

    private ChurchAdminEventPublisherImpl publisher;

    @BeforeEach
    void setUp() {
        publisher = new ChurchAdminEventPublisherImpl(kafkaTemplate);
        ReflectionTestUtils.setField(publisher, "churchAdminUpdatedEventTopic", "church-admin-updated-topic");
    }

    @Test
    void publish_wrapsBareExecutionExceptionWithoutCause() throws Exception {
        ChurchAdminUpdatedEvent event = ChurchAdminUpdatedEvent.builder()
                .eventId("55").activate(true).churchId(5L).memberId(100L).build();
        @SuppressWarnings("unchecked")
        CompletableFuture<SendResult<String, Object>> ack = mock(CompletableFuture.class);
        when(kafkaTemplate.send(eq("church-admin-updated-topic"), eq("100"), eq(event))).thenReturn(ack);
        ExecutionException bare = new ExecutionException("ack lost", null);
        doThrow(bare).when(ack).get(5L, TimeUnit.SECONDS);

        KafkaMessagingException ex = assertThrows(KafkaMessagingException.class,
                () -> publisher.publishChurchAdminUpdated(event));

        assertSame(bare, ex.getCause());
    }
}
