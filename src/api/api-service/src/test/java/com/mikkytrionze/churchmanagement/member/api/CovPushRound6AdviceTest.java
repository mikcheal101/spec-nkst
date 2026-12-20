package com.mikkytrionze.churchmanagement.member.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * T081 Round 6: pins the remaining {@code envelope} request-id side at line
 * 137 — a blank MDC correlation id (with no usable header) still falls back
 * to a generated UUID instead of propagating the blank value.
 */
class CovPushRound6AdviceTest {

    private final MemberProfileControllerAdvice advice = new MemberProfileControllerAdvice();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void blankMdcFallsBackToGeneratedUuid() {
        MDC.put("correlationId", "   ");
        MockHttpServletRequest request =
                new MockHttpServletRequest("POST", "/api/v1/members/me/profile/photo");

        var response = advice.handleUnauthenticated(
                new MemberProfileService.UnauthenticatedException(), request);

        assertEquals(401, response.getStatusCode().value());
        Object requestId = response.getBody().get("requestId");
        assertNotNull(requestId);
        assertFalse(requestId.toString().isBlank());
        assertNotEquals("   ", requestId.toString());
    }
}
