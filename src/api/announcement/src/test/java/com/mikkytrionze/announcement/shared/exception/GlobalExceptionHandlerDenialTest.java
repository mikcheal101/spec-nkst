package com.mikkytrionze.announcement.shared.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import org.apache.kafka.common.errors.ResourceNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;

/**
 * T019 - every denial returns the identical 403 body with message
 * "Access denied", code AUTHZ_FORBIDDEN and null details.
 */
@ExtendWith(MockitoExtension.class)
class GlobalExceptionHandlerDenialTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Mock
    private HttpServletRequest request;

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    private void stubRequest(String correlationHeader, String path) {
        when(request.getHeader("X-Correlation-ID")).thenReturn(correlationHeader);
        when(request.getRequestURI()).thenReturn(path);
    }

    @Test
    void accessDeniedAlwaysSaysAccessDenied() {
        stubRequest("cid-1", "/api/v1/announcements/5");

        ResponseEntity<ErrorResponse> response =
                handler.handleDenied(new AccessDeniedException("Church scope denied"), request);

        assertThat(response.getStatusCode().value()).isEqualTo(403);
        assertThat(response.getBody().code()).isEqualTo("AUTHZ_FORBIDDEN");
        assertThat(response.getBody().message()).isEqualTo("Access denied");
        assertThat(response.getBody().error()).isEqualTo("Forbidden");
        assertThat(response.getBody().details()).isNull();
        assertThat(response.getBody().correlationId()).isEqualTo("cid-1");
        assertThat(response.getHeaders().getFirst("X-Correlation-ID")).isEqualTo("cid-1");
    }

    @Test
    void resourceNotFoundSharesIdenticalForbiddenBody() {
        stubRequest("cid-2", "/api/v1/announcements/404");

        ResponseEntity<ErrorResponse> response =
                handler.handleNotFound(new ResourceNotFoundException("missing"), request);

        assertThat(response.getStatusCode().value()).isEqualTo(403);
        assertThat(response.getBody().code()).isEqualTo("AUTHZ_FORBIDDEN");
        assertThat(response.getBody().message()).isEqualTo("Access denied");
        assertThat(response.getBody().details()).isNull();
    }

    @Test
    void forbiddenStatusForcesAccessDeniedMessage() {
        stubRequest("cid-3", "/api/v1/announcements");

        ResponseEntity<ErrorResponse> response = handler.handleStatus(
                new ResponseStatusException(HttpStatus.FORBIDDEN, "custom-reason"), request);

        assertThat(response.getStatusCode().value()).isEqualTo(403);
        assertThat(response.getBody().code()).isEqualTo("AUTHZ_FORBIDDEN");
        assertThat(response.getBody().message()).isEqualTo("Access denied");
        assertThat(response.getBody().details()).isNull();
    }

    @Test
    void notFoundStatusSharesIdenticalForbiddenBody() {
        stubRequest("cid-4", "/api/v1/announcements/404");

        ResponseEntity<ErrorResponse> denied =
                handler.handleDenied(new AccessDeniedException("denied"), request);
        ResponseEntity<ErrorResponse> missing = handler.handleStatus(
                new ResponseStatusException(HttpStatus.NOT_FOUND), request);

        assertThat(missing.getStatusCode().value()).isEqualTo(403);
        assertThat(missing.getBody().code()).isEqualTo(denied.getBody().code());
        assertThat(missing.getBody().message()).isEqualTo("Access denied");
        assertThat(missing.getBody().error()).isEqualTo(denied.getBody().error());
        assertThat(missing.getBody().details()).isNull();
    }
}
