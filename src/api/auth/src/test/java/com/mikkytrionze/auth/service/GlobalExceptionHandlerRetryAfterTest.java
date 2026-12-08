package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.application.exception.ApiErrorResponse;
import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.application.exception.GlobalExceptionHandler;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * T180 (019; Odin M3) — the {@code Retry-After} signal is emitted for both
 * 429 (rate-limited) and 503 (temporarily unavailable, e.g. a logout whose
 * blacklist write failed) whenever details carry {@code retryAfterSeconds}.
 * Statuses without the signal stay header-free.
 */
@ExtendWith(MockitoExtension.class)
class GlobalExceptionHandlerRetryAfterTest {

    @InjectMocks
    private GlobalExceptionHandler globalExceptionHandler;

    private HttpServletRequest request() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn("/api/v1/auth/sign-out");
        when(request.getHeader("X-Correlation-ID")).thenReturn("corr-1");
        return request;
    }

    @Test
    void rateLimited429WithRetryAfter_emitsHeader() {
        ApiException ex = new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                "Too many requests", Map.of("retryAfterSeconds", 900));

        ResponseEntity<ApiErrorResponse> response =
                globalExceptionHandler.handleApiException(ex, request());

        assertEquals(429, response.getStatusCode().value());
        assertEquals("900", response.getHeaders().getFirst("Retry-After"));
    }

    @Test
    void serviceUnavailable503WithRetryAfter_emitsHeader() {
        ApiException ex = new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                "Sign-out is temporarily unavailable. Please try again.", Map.of("retryAfterSeconds", 30));

        ResponseEntity<ApiErrorResponse> response =
                globalExceptionHandler.handleApiException(ex, request());

        assertEquals(503, response.getStatusCode().value());
        assertEquals("30", response.getHeaders().getFirst("Retry-After"));
    }

    @Test
    void serviceUnavailable503WithoutRetryAfter_emitsNoHeader() {
        ApiException ex = new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                "Step-up is temporarily unavailable. Please try again.", Map.of("other", "signal"));

        ResponseEntity<ApiErrorResponse> response =
                globalExceptionHandler.handleApiException(ex, request());

        assertEquals(503, response.getStatusCode().value());
        assertNull(response.getHeaders().getFirst("Retry-After"));
    }

    @Test
    void internalError500_emitsNoRetryAfterHeader() {
        ApiException ex = new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "An unexpected error occurred");

        ResponseEntity<ApiErrorResponse> response =
                globalExceptionHandler.handleApiException(ex, request());

        assertEquals(500, response.getStatusCode().value());
        assertNull(response.getHeaders().getFirst("Retry-After"));
    }
}
