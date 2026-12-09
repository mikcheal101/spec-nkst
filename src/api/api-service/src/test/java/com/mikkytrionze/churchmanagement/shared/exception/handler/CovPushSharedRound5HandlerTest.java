package com.mikkytrionze.churchmanagement.shared.exception.handler;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import com.mikkytrionze.churchmanagement.shared.dto.response.ErrorResponse;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.exception.SelfRoleChangeNotAllowedException;
import com.mikkytrionze.churchmanagement.shared.exception.TierValidationException;

/**
 * T081 round-5: reachable misses in {@link GlobalExceptionHandlerSupport} and
 * {@link GlobalExceptionHandler}.
 *
 * <p>Pins the conflict-field mapping, every correlation-id fallback, details
 * omission, {@code Retry-After} gating, the two previously uncalled handlers,
 * and both data-integrity branch sides. Documented dead side (proof, not
 * forced): {@code GlobalExceptionHandler} line 156
 * {@code getMostSpecificCause() != null} — Spring's
 * {@code NestedRuntimeException} never returns null there (it returns
 * {@code this} at minimum) — is pinned via a mock purely to lock the
 * defensive fallback behavior.
 */
class CovPushSharedRound5HandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    private static MockHttpServletRequest requestWith(String correlationId) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/v1/members");
        if (correlationId != null) {
            request.addHeader("X-Correlation-ID", correlationId);
        }
        return request;
    }

    @Test
    void conflictCodesMapToFields() {
        assertEquals(Map.of("conflictingField", "phone"), GlobalExceptionHandlerSupport
                .conflictDetails(new ConflictException("PHONE_CONFLICT", "m")));
        assertEquals(Map.of("conflictingField", "phone"), GlobalExceptionHandlerSupport
                .conflictDetails(new ConflictException("PHONE_ALREADY_EXISTS", "m")));
        assertEquals(Map.of("conflictingField", "email"), GlobalExceptionHandlerSupport
                .conflictDetails(new ConflictException("EMAIL_CONFLICT", "m")));
        assertEquals(Map.of("conflictingField", "email"), GlobalExceptionHandlerSupport
                .conflictDetails(new ConflictException("EMAIL_ALREADY_EXISTS", "m")));
        assertNull(GlobalExceptionHandlerSupport
                .conflictDetails(new ConflictException("MEMBER_EXISTS", "m")));
        assertNull(GlobalExceptionHandlerSupport.conflictDetails(new ConflictException(null, "m")));
        assertNull(GlobalExceptionHandlerSupport.conflictDetails(new ConflictException("m")));
    }

    @Test
    void buildCorrelationIdFallbacks() {
        ResponseEntity<ErrorResponse> echoed = GlobalExceptionHandlerSupport.build(
                HttpStatus.BAD_REQUEST, "BAD_REQUEST", "bad", requestWith("caller-1"), null);
        assertEquals("caller-1", echoed.getBody().getCorrelationId());
        assertEquals("caller-1", echoed.getHeaders().getFirst("X-Correlation-ID"));

        MDC.put("correlationId", "mdc-1");
        ResponseEntity<ErrorResponse> fromMdc = GlobalExceptionHandlerSupport.build(
                HttpStatus.BAD_REQUEST, "BAD_REQUEST", "bad", requestWith("   "), null);
        assertEquals("mdc-1", fromMdc.getBody().getCorrelationId());

        MDC.clear();
        ResponseEntity<ErrorResponse> generated = GlobalExceptionHandlerSupport.build(
                HttpStatus.BAD_REQUEST, "BAD_REQUEST", "bad", requestWith(null), null);
        assertNotNull(generated.getBody().getCorrelationId());
        assertFalse(generated.getBody().getCorrelationId().isBlank());

        MDC.put("correlationId", "  ");
        ResponseEntity<ErrorResponse> regenerated = GlobalExceptionHandlerSupport.build(
                HttpStatus.BAD_REQUEST, "BAD_REQUEST", "bad", requestWith(null), null);
        assertFalse(regenerated.getBody().getCorrelationId().isBlank());
    }

    @Test
    void buildDetailsOmission() {
        assertNull(GlobalExceptionHandlerSupport.build(HttpStatus.BAD_REQUEST, "C", "m",
                requestWith("c"), null).getBody().getDetails());
        assertNull(GlobalExceptionHandlerSupport.build(HttpStatus.BAD_REQUEST, "C", "m",
                requestWith("c"), Map.<String, Object>of()).getBody().getDetails());
        assertEquals(Map.<String, Object>of("k", "v"), GlobalExceptionHandlerSupport.build(
                HttpStatus.BAD_REQUEST, "C", "m", requestWith("c"), Map.<String, Object>of("k", "v"))
                .getBody().getDetails());
    }

    @Test
    void buildRetryAfterGating() {
        ResponseEntity<ErrorResponse> limited = GlobalExceptionHandlerSupport.build(
                HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "slow", requestWith("c"),
                Map.<String, Object>of("retryAfterSeconds", 30));
        assertEquals("30", limited.getHeaders().getFirst("Retry-After"));

        ResponseEntity<ErrorResponse> noDetails = GlobalExceptionHandlerSupport.build(
                HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "slow", requestWith("c"), null);
        assertNull(noDetails.getHeaders().getFirst("Retry-After"));

        ResponseEntity<ErrorResponse> noNumber = GlobalExceptionHandlerSupport.build(
                HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "slow", requestWith("c"),
                Map.<String, Object>of("other", "x"));
        assertNull(noNumber.getHeaders().getFirst("Retry-After"));
    }

    @Test
    void tierAndSelfRoleHandlersPinContract() {
        ResponseEntity<ErrorResponse> tier = handler.handleTierValidation(
                new TierValidationException("bad tier"), requestWith("c"));
        assertEquals(HttpStatus.BAD_REQUEST, tier.getStatusCode());
        assertEquals(TierValidationException.CODE, tier.getBody().getCode());
        assertEquals("bad tier", tier.getBody().getMessage());

        ResponseEntity<ErrorResponse> selfRole = handler.handleSelfRoleChange(
                new SelfRoleChangeNotAllowedException("ELDER"), requestWith("c"));
        assertEquals(HttpStatus.FORBIDDEN, selfRole.getStatusCode());
        assertEquals(SelfRoleChangeNotAllowedException.CODE, selfRole.getBody().getCode());
    }

    @Test
    void dataIntegrityNullRawFallsBackToGeneric() {
        ResponseEntity<ErrorResponse> fallback = handler.handleDataIntegrity(
                new org.springframework.dao.DataIntegrityViolationException(null), requestWith("c"));
        assertEquals(HttpStatus.CONFLICT, fallback.getStatusCode());
        assertEquals("CONFLICT", fallback.getBody().getCode());

        org.springframework.dao.DataIntegrityViolationException mocked =
                mock(org.springframework.dao.DataIntegrityViolationException.class);
        when(mocked.getMostSpecificCause()).thenReturn(null);
        when(mocked.getMessage()).thenReturn("boom");
        ResponseEntity<ErrorResponse> direct = handler.handleDataIntegrity(mocked, requestWith("c"));
        assertEquals("CONFLICT", direct.getBody().getCode());
        assertTrue(direct.getBody().getMessage().contains("existing data"));
    }

    @Test
    void dataIntegrityNamedConstraints() {
        ResponseEntity<ErrorResponse> assignment = handler.handleDataIntegrity(
                new org.springframework.dao.DataIntegrityViolationException(
                        "Duplicate entry 'x' for key 'uk_scaa_active_church_assignee'"),
                requestWith("c"));
        assertEquals("ASSIGNMENT_DUPLICATE", assignment.getBody().getCode());

        ResponseEntity<ErrorResponse> church = handler.handleDataIntegrity(
                new org.springframework.dao.DataIntegrityViolationException(
                        "Duplicate entry 'x' for key 'uk_church_parent_active_name'"),
                requestWith("c"));
        assertEquals("SUBCHURCH_DUPLICATE", church.getBody().getCode());
    }
}
