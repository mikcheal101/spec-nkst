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
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.server.ResponseStatusException;

/**
 * Locks the rate-limit envelope contract through the public handler API: a 429
 * without retry details carries no {@code Retry-After} header, and a 400 with
 * field-error details likewise omits it while keeping the details body.
 */
@ExtendWith(MockitoExtension.class)
class GlobalExceptionHandlerRetryAfterTest {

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
    void rateLimitedWithoutDetailsOmitsRetryAfter() {
        stubRequest("cid-429");

        ResponseEntity<ErrorResponse> response =
                handler.handleStatus(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS), request);

        assertThat(response.getStatusCode().value()).isEqualTo(429);
        assertThat(response.getHeaders().getFirst("Retry-After")).isNull();
        assertThat(response.getHeaders().getFirst("X-Correlation-ID")).isEqualTo("cid-429");
    }

    @Test
    void validationDetailsDoNotProduceRetryAfter() throws Exception {
        stubRequest("cid-400");
        BeanPropertyBindingResult binding = new BeanPropertyBindingResult(new Object(), "create");
        binding.addError(new FieldError("create", "title", "must not be blank"));
        MethodArgumentNotValidException exception = new MethodArgumentNotValidException(
                new org.springframework.core.MethodParameter(Object.class.getMethod("toString"), -1),
                binding);

        ResponseEntity<ErrorResponse> response = handler.handleValidation(exception, request);

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getHeaders().getFirst("Retry-After")).isNull();
        assertThat(response.getBody().details()).containsKey("fieldErrors");
    }
}
