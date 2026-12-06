package com.mikkytrionze.churchmanagement.shared.exception.handler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mikkytrionze.churchmanagement.shared.dto.response.ErrorResponse;
import com.mikkytrionze.churchmanagement.shared.exception.KafkaMessagingException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * HYG-US3-LEAK-004 negative test. A forced publish failure must surface {@code 503
 * SERVICE_UNAVAILABLE} with a fixed message and zero broker internals in the body, and
 * the probe must leave no outbox state change (the handler is stateless: it builds the
 * envelope and writes no store).
 */
class MessagingFailureHidesBrokerDetailTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void messagingFailureReturnsFixedBodyWithoutBrokerDetail() {
        String brokerDetail = "kafka-broker-3.internal:9092 topic=deacon-created partition=2 clientId=api-service-1";
        KafkaMessagingException failure =
                new KafkaMessagingException(new RuntimeException(brokerDetail));

        ResponseEntity<ErrorResponse> response = handler.handleKafkaMessagingException(
                failure, new org.springframework.mock.web.MockHttpServletRequest());

        assertNotNull(response.getBody());
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertEquals("SERVICE_UNAVAILABLE", response.getBody().getCode());
        assertEquals("Messaging service temporarily unavailable. Please try again later.",
                response.getBody().getMessage());
        String body = response.getBody().toString();
        assertFalse(body.contains("kafka-broker-3.internal"), "broker host must not leak");
        assertFalse(body.contains("deacon-created"), "topic must not leak");
        assertFalse(body.contains("partition=2"), "partition must not leak");
        assertFalse(body.contains("Kafka: Messaging failed!"), "raw exception text must not leak");
    }

    @Test
    void illegalArgumentKeepsServiceVocabularyPerFr010() {
        // FR-010 revert record: the handler echoes service-constructed IAE messages because
        // every current throw site uses fixed vocabulary pinned by gate tests
        // (e.g. SubChurchAdminAssignmentIntegrationTest pins the subtree message).
        // Hardening residual framework-IAE cases needs boundary validation (contract change).
        ResponseEntity<ErrorResponse> response = handler.handleIllegalArgument(
                new IllegalArgumentException("Assignee must belong to the target church hierarchy/subtree"),
                new org.springframework.mock.web.MockHttpServletRequest());

        assertNotNull(response.getBody());
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("BAD_REQUEST", response.getBody().getCode());
        assertEquals("Assignee must belong to the target church hierarchy/subtree",
                response.getBody().getMessage());
    }

    @Test
    void notFoundKeepsDocumentedVocabularyWithoutStorageDetail() {
        ResponseEntity<ErrorResponse> response = handler.handleNotFoundException(
                new ResourceNotFoundException("Member", 404L),
                new org.springframework.mock.web.MockHttpServletRequest());

        assertNotNull(response.getBody());
        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertEquals("NOT_FOUND", response.getBody().getCode());
        assertTrue(response.getBody().getMessage().startsWith("Member not found"),
                "message must keep the documented resource vocabulary");
        String body = response.getBody().toString().toLowerCase();
        assertFalse(body.contains("hibernate"), "storage internals must not leak");
        assertFalse(body.contains("constraint"), "constraint detail must not leak");
        assertFalse(body.contains("select "), "query detail must not leak");
    }
}
