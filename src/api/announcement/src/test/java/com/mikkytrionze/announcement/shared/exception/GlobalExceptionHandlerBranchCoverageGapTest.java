package com.mikkytrionze.announcement.shared.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.server.ResponseStatusException;

/**
 * T199 - covers the error envelope branches: status-specific codes, reason fallbacks,
 * field-error details, and every correlation-id source.
 */
@ExtendWith(MockitoExtension.class)
class GlobalExceptionHandlerBranchCoverageGapTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Mock private HttpServletRequest request;

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    private void stubRequest(String correlationHeader) {
        when(request.getHeader("X-Correlation-ID")).thenReturn(correlationHeader);
        when(request.getRequestURI()).thenReturn("/api/v1/announcements");
    }

    @Test
    void unauthorizedKeepsTheReasonAndMapsTheCode() {
        stubRequest("cid-1");

        ResponseEntity<ErrorResponse> response =
                handler.handleStatus(new ResponseStatusException(HttpStatus.UNAUTHORIZED, "expired"), request);

        assertThat(response.getStatusCode().value()).isEqualTo(401);
        assertThat(response.getBody().code()).isEqualTo("AUTH_UNAUTHORIZED");
        assertThat(response.getBody().message()).isEqualTo("expired");
        assertThat(response.getBody().correlationId()).isEqualTo("cid-1");
        assertThat(response.getHeaders().getFirst("X-Correlation-ID")).isEqualTo("cid-1");
    }

    @Test
    void forbiddenForcesAccessDeniedAndNotFoundSharesIdenticalDenial() {
        stubRequest(null);

        ResponseEntity<ErrorResponse> denied =
                handler.handleStatus(new ResponseStatusException(HttpStatus.FORBIDDEN), request);
        ResponseEntity<ErrorResponse> missing =
                handler.handleStatus(new ResponseStatusException(HttpStatus.NOT_FOUND), request);

        assertThat(denied.getBody().code()).isEqualTo("AUTHZ_FORBIDDEN");
        assertThat(denied.getBody().message()).isEqualTo("Access denied");
        assertThat(denied.getBody().details()).isNull();
        assertThat(missing.getStatusCode().value()).isEqualTo(403);
        assertThat(missing.getBody().code()).isEqualTo("AUTHZ_FORBIDDEN");
        assertThat(missing.getBody().message()).isEqualTo("Access denied");
    }

    @Test
    void tooManyRequestsWithoutDetailsSkipsTheRetryAfterHeader() {
        stubRequest(null);

        ResponseEntity<ErrorResponse> response =
                handler.handleStatus(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS), request);

        assertThat(response.getStatusCode().value()).isEqualTo(429);
        assertThat(response.getHeaders().getFirst("Retry-After")).isNull();
    }

    @Test
    void directHandlersMapStatusAndCode() {
        stubRequest(null);

        assertThat(handler.handleBadRequest(new IllegalArgumentException("bad"), request)
                        .getStatusCode().value()).isEqualTo(400);
        assertThat(handler.handleBadRequest(new IllegalArgumentException("bad"), request)
                        .getBody().code()).isEqualTo("BAD_REQUEST");
        assertThat(handler.handleDenied(new AccessDeniedException("no"), request)
                        .getStatusCode().value()).isEqualTo(403);
        assertThat(handler.handleDenied(new AccessDeniedException("no"), request)
                        .getBody().code()).isEqualTo("AUTHZ_FORBIDDEN");
        assertThat(handler.handleAuth(new BadCredentialsException("bad"), request)
                        .getStatusCode().value()).isEqualTo(401);
        assertThat(handler.handleGeneric(new RuntimeException("boom"), request)
                        .getStatusCode().value()).isEqualTo(500);
        assertThat(handler.handleGeneric(new RuntimeException("boom"), request)
                        .getBody().code()).isEqualTo("INTERNAL_ERROR");
    }

    @Test
    void validationReportsFieldErrors() throws Exception {
        stubRequest(null);
        BeanPropertyBindingResult binding = new BeanPropertyBindingResult(new Object(), "create");
        binding.addError(new FieldError("create", "title", "must not be blank"));
        MethodArgumentNotValidException exception = new MethodArgumentNotValidException(
                new org.springframework.core.MethodParameter(Object.class.getMethod("toString"), -1),
                binding);

        ResponseEntity<ErrorResponse> response = handler.handleValidation(exception, request);

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody().code()).isEqualTo("VALIDATION_ERROR");
        assertThat(response.getBody().details()).containsKey("fieldErrors");
    }

    @Test
    void mdcCorrelationIsReusedWhenTheHeaderIsAbsent() {
        MDC.put("correlationId", "mdc-1");
        stubRequest(null);

        ResponseEntity<ErrorResponse> response =
                handler.handleStatus(new ResponseStatusException(HttpStatus.NOT_FOUND), request);

        assertThat(response.getBody().correlationId()).isEqualTo("mdc-1");
        assertThat(response.getHeaders().getFirst("X-Correlation-ID")).isEqualTo("mdc-1");
    }

    @Test
    void blankMdcCorrelationFallsBackToGeneratedId() {
        MDC.put("correlationId", "   ");
        stubRequest(null);

        ResponseEntity<ErrorResponse> response =
                handler.handleStatus(new ResponseStatusException(HttpStatus.NOT_FOUND), request);

        assertThat(response.getBody().correlationId()).isNotBlank();
        assertThat(response.getBody().correlationId()).isNotEqualTo("   ");
    }

    @Test
    void correlationIsGeneratedWhenHeaderAndMdcAreAbsent() {
        stubRequest("   ");

        ResponseEntity<ErrorResponse> response =
                handler.handleStatus(new ResponseStatusException(HttpStatus.NOT_FOUND), request);

        assertThat(response.getBody().correlationId()).isNotBlank();
        assertThat(response.getBody().path()).isEqualTo("/api/v1/announcements");
    }

    @Test
    void detailsAreOmittedWhenEmpty() {
        stubRequest("cid-9");

        ResponseEntity<ErrorResponse> response =
                handler.handleBadRequest(new IllegalArgumentException("bad"), request);

        assertThat(response.getBody().details()).isNull();
        assertThat(response.getBody().correlationId()).isEqualTo("cid-9");
    }
}
