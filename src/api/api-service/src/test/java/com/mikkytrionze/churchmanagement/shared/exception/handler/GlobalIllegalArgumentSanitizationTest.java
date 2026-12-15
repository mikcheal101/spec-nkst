package com.mikkytrionze.churchmanagement.shared.exception.handler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.mikkytrionze.churchmanagement.shared.dto.response.ErrorResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * ASD-STE100 M2 closeout: the {@code IllegalArgumentException} handler must
 * not echo raw text (which may carry table, column, or validation detail).
 * Every IAE fails as 400 with fixed vocabulary; raw text stays server-side.
 */
class GlobalIllegalArgumentSanitizationTest {

    private static final String FIXED_MESSAGE = "Request is malformed";

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void tableTextNeverReachesTheBody() {
        String raw = "column \"ssn\" violates check on table \"members\": "
                + "SELECT id FROM members WHERE ssn = 'x'";
        ResponseEntity<ErrorResponse> response = handler.handleIllegalArgument(
                new IllegalArgumentException(raw),
                new org.springframework.mock.web.MockHttpServletRequest());

        assertNotNull(response.getBody());
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("BAD_REQUEST", response.getBody().getCode());
        assertEquals(FIXED_MESSAGE, response.getBody().getMessage());
        String body = response.getBody().toString();
        assertFalse(body.contains("members"), "table name must not leak");
        assertFalse(body.contains("ssn"), "column name must not leak");
        assertFalse(body.contains("SELECT"), "query text must not leak");
        assertFalse(body.contains(raw), "raw exception text must not leak");
    }

    @Test
    void differentRawMessagesShareOneFixedBody() {
        ResponseEntity<ErrorResponse> first = handler.handleIllegalArgument(
                new IllegalArgumentException("first table members detail"),
                new org.springframework.mock.web.MockHttpServletRequest());
        ResponseEntity<ErrorResponse> second = handler.handleIllegalArgument(
                new IllegalArgumentException("second column ssn detail"),
                new org.springframework.mock.web.MockHttpServletRequest());

        assertNotNull(first.getBody());
        assertNotNull(second.getBody());
        assertEquals(first.getBody().getCode(), second.getBody().getCode());
        assertEquals(first.getBody().getMessage(), second.getBody().getMessage());
        assertEquals(FIXED_MESSAGE, second.getBody().getMessage());
        assertEquals(first.getStatusCode(), second.getStatusCode());
    }
}
