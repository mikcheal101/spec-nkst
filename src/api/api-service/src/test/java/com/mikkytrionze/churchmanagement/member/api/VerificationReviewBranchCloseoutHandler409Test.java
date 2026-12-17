package com.mikkytrionze.churchmanagement.member.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.persistence.OptimisticLockException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * ASD-STE100 closeout: pins the NEW 409 {@code handleStaleVersionWrite}
 * mapping (OptimisticLockException / OptimisticLockingFailureException /
 * EmptyResultDataAccessException) plus the {@code versionConflict} envelope
 * shape. Fail-closed fixed vocabulary; raw persistence text stays server-side.
 */
class VerificationReviewBranchCloseoutHandler409Test {

    private static final String FIXED_MESSAGE = "Verification review version is stale;"
            + " read again and retry with the newest version";

    private final MemberVerificationExceptionHandler advice =
            new MemberVerificationExceptionHandler();

    private static MockHttpServletRequest request(String correlation) {
        MockHttpServletRequest req =
                new MockHttpServletRequest("POST", "/api/v1/verifications/review/decision");
        if (correlation != null) {
            req.addHeader("X-Correlation-ID", correlation);
        }
        return req;
    }

    private static void assertVersionConflictEnvelope(
            ResponseEntity<Map<String, Object>> response, String expectedCorrelation) {
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals(409, response.getStatusCode().value());
        assertNotNull(response.getBody());
        Map<String, Object> body = response.getBody();
        assertEquals("VERSION_CONFLICT", body.get("code"));
        assertEquals(FIXED_MESSAGE, body.get("message"));
        assertEquals("Conflict", body.get("error"));
        assertEquals(409, body.get("status"));
        assertNotNull(body.get("timestamp"));
        assertFalse(body.get("timestamp").toString().isBlank());
        assertEquals(expectedCorrelation, body.get("correlationId"));
        assertEquals(expectedCorrelation,
                response.getHeaders().getFirst("X-Correlation-ID"));
    }

    private static void assertNoPersistenceLeak(String bodyText) {
        assertFalse(bodyText.contains("member_verification_status"),
                "table name must never leak: " + bodyText);
        assertFalse(bodyText.contains("update "),
                "SQL text must never leak: " + bodyText);
        assertFalse(bodyText.contains("UPDATE "),
                "SQL text must never leak: " + bodyText);
        assertFalse(bodyText.contains("SQLSTATE"),
                "SQLSTATE must never leak: " + bodyText);
        assertFalse(bodyText.contains("Batch update"),
                "persistence detail must never leak: " + bodyText);
    }

    @Test
    void jpaOptimisticLockExceptionMapsTo409WithEchoedCorrelation() {
        OptimisticLockException ex = new OptimisticLockException(
                "Row was updated or deleted by another transaction -- "
                        + "member_verification_status update failed; SQLSTATE 23505");
        ResponseEntity<Map<String, Object>> response =
                advice.handleStaleVersionWrite(ex, request("corr-409-a"));
        assertVersionConflictEnvelope(response, "corr-409-a");
        assertNoPersistenceLeak(response.getBody().toString());
    }

    @Test
    void springOptimisticLockingFailureMapsTo409WithGeneratedCorrelation() {
        OptimisticLockingFailureException ex = new OptimisticLockingFailureException(
                "Batch update returned unexpected row count from update "
                        + "member_verification_status; SQLSTATE 40001");
        ResponseEntity<Map<String, Object>> response =
                advice.handleStaleVersionWrite(ex, request(null));
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("VERSION_CONFLICT", response.getBody().get("code"));
        assertEquals(FIXED_MESSAGE, response.getBody().get("message"));
        Object correlation = response.getBody().get("correlationId");
        assertNotNull(correlation);
        assertFalse(correlation.toString().isBlank());
        assertEquals(correlation.toString(),
                response.getHeaders().getFirst("X-Correlation-ID"));
        assertNoPersistenceLeak(response.getBody().toString());
    }

    @Test
    void emptyResultMapsTo409WithBlankHeaderFallingBackToUuid() {
        EmptyResultDataAccessException ex =
                new EmptyResultDataAccessException("member_verification_status not found", 1);
        MockHttpServletRequest req = request("   ");
        ResponseEntity<Map<String, Object>> response =
                advice.handleStaleVersionWrite(ex, req);
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("VERSION_CONFLICT", response.getBody().get("code"));
        assertEquals(FIXED_MESSAGE, response.getBody().get("message"));
        Object correlation = response.getBody().get("correlationId");
        assertNotNull(correlation);
        assertFalse(correlation.toString().isBlank());
        assertNotEquals("   ", correlation.toString());
        assertNoPersistenceLeak(response.getBody().toString());
    }

    @Test
    void versionConflictEnvelopeHasFixedShapeAndNeverEchoesCause() {
        OptimisticLockingFailureException ex = new OptimisticLockingFailureException(
                "evil member_verification_status update SQLSTATE detail");
        ResponseEntity<Map<String, Object>> response =
                advice.handleStaleVersionWrite(ex, request("corr-shape-1"));
        assertVersionConflictEnvelope(response, "corr-shape-1");
        assertTrue(response.getBody().containsKey("code"));
        assertTrue(response.getBody().containsKey("correlationId"));
        assertTrue(response.getBody().containsKey("error"));
        assertTrue(response.getBody().containsKey("message"));
        assertTrue(response.getBody().containsKey("status"));
        assertTrue(response.getBody().containsKey("timestamp"));
        assertEquals(6, response.getBody().size());
        String flat = response.getBody().toString();
        assertFalse(flat.contains("evil"), "cause text must never be echoed: " + flat);
        assertNoPersistenceLeak(flat);
    }

    @Test
    void eachStaleWriteShapeSharesOneFixedVocabulary() {
        RuntimeException[] shapes = {
            new OptimisticLockException("t1 member_verification_status"),
            new OptimisticLockingFailureException("t2 update member_verification_status"),
            new EmptyResultDataAccessException("t3", 1)
        };
        for (RuntimeException shape : shapes) {
            ResponseEntity<Map<String, Object>> response =
                    advice.handleStaleVersionWrite(shape, request("corr-fixed"));
            assertEquals(409, response.getStatusCode().value());
            assertEquals("VERSION_CONFLICT", response.getBody().get("code"));
            assertEquals(FIXED_MESSAGE, response.getBody().get("message"));
            assertNoPersistenceLeak(response.getBody().toString());
        }
    }
}
