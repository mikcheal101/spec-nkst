package com.mikkytrionze.churchmanagement.member.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationService;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * ASD-STE100 H2 closeout: the legacy unknown-member path must not act as a
 * numeric-ID existence oracle. Unknown IDs and malformed IDs share one fixed
 * 422 {@code VALIDATION_FAILED} vocabulary with no input echo in the body.
 */
class VerificationSubjectNotFoundOracleCloseoutTest {

    private static final String FIXED_MESSAGE = "Verification input validation failed";

    private static final Map<String, String> FIXED_FIELDS =
            Map.of("memberId", "memberId is invalid");

    private final MemberVerificationExceptionHandler advice =
            new MemberVerificationExceptionHandler();

    private static MockHttpServletRequest request() {
        return new MockHttpServletRequest("POST", "/api/v1/members/legacy/verify");
    }

    @Test
    void unknownIdUsesFixedVocabularyWithoutDigitEcho() {
        ResponseEntity<Map<String, Object>> response = advice.handleSubjectNotFound(
                new MemberVerificationService.VerificationSubjectNotFoundException(999L),
                request());

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("VALIDATION_FAILED", response.getBody().get("error"));
        assertEquals(FIXED_MESSAGE, response.getBody().get("message"));
        assertEquals(FIXED_FIELDS, response.getBody().get("fields"));
        assertFalse(String.valueOf(response.getBody().get("message")).contains("999"),
                "numeric id must not echo in message");
        assertFalse(String.valueOf(response.getBody().get("fields")).contains("999"),
                "numeric id must not echo in fields");
    }

    @Test
    void differentUnknownIdsShareOneByteIdenticalShape() {
        ResponseEntity<Map<String, Object>> first = advice.handleSubjectNotFound(
                new MemberVerificationService.VerificationSubjectNotFoundException(999L),
                request());
        ResponseEntity<Map<String, Object>> second = advice.handleSubjectNotFound(
                new MemberVerificationService.VerificationSubjectNotFoundException(424242L),
                request());

        assertNotNull(first.getBody());
        assertNotNull(second.getBody());
        assertEquals(first.getBody().get("status"), second.getBody().get("status"));
        assertEquals(first.getBody().get("error"), second.getBody().get("error"));
        assertEquals(first.getBody().get("message"), second.getBody().get("message"));
        assertEquals(first.getBody().get("fields"), second.getBody().get("fields"));
        assertFalse(String.valueOf(second.getBody().get("message")).contains("424242"),
                "numeric id must not echo in message");
        assertFalse(String.valueOf(second.getBody().get("fields")).contains("424242"),
                "numeric id must not echo in fields");
    }

    @Test
    void malformedIdMatchesUnknownIdShape() {
        ResponseEntity<Map<String, Object>> malformed = advice.handleSubjectNotFound(
                new MemberVerificationService.VerificationSubjectNotFoundException(null),
                request());
        ResponseEntity<Map<String, Object>> unknown = advice.handleSubjectNotFound(
                new MemberVerificationService.VerificationSubjectNotFoundException(999L),
                request());

        assertNotNull(malformed.getBody());
        assertNotNull(unknown.getBody());
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, malformed.getStatusCode());
        assertEquals(unknown.getBody().get("message"), malformed.getBody().get("message"));
        assertEquals(unknown.getBody().get("fields"), malformed.getBody().get("fields"));
    }
}
