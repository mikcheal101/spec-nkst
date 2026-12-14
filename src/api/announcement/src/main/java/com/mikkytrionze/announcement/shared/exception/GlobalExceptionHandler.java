package com.mikkytrionze.announcement.shared.exception;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("fieldErrors", ex.getBindingResult().getFieldErrors().stream()
                .map(e -> Map.of("field", e.getField(), "message", String.valueOf(e.getDefaultMessage())))
                .collect(Collectors.toList()));
        return build(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Request validation failed", request, details);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleNotReadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
        String field = resolveField(ex);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("fieldErrors", List.of(Map.of("field", field, "message", "Malformed or invalid request body")));
        return build(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Request validation failed", request, details);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleConflict(DataIntegrityViolationException ex, HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, "CONFLICT", "Request conflicts with current state", request, null);
    }

    @ExceptionHandler(PersistenceException.class)
    public ResponseEntity<ErrorResponse> handlePersistence(PersistenceException ex, HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, "CONFLICT", "Request conflicts with current state", request, null);
    }

    @ExceptionHandler(StatusRuntimeException.class)
    public ResponseEntity<ErrorResponse> handleGrpc(StatusRuntimeException ex, HttpServletRequest request) {
        Status.Code code = ex.getStatus().getCode();
        if (code == Status.Code.INVALID_ARGUMENT) return grpc(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", code, request);
        if (code == Status.Code.NOT_FOUND) return grpc(HttpStatus.NOT_FOUND, "NOT_FOUND", code, request);
        if (code == Status.Code.PERMISSION_DENIED) return grpc(HttpStatus.FORBIDDEN, "AUTHZ_FORBIDDEN", code, request);
        if (code == Status.Code.UNAUTHENTICATED) return grpc(HttpStatus.UNAUTHORIZED, "AUTH_UNAUTHORIZED", code, request);
        if (code == Status.Code.ALREADY_EXISTS) return grpc(HttpStatus.CONFLICT, "CONFLICT", code, request);
        return grpc(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", code, request);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorResponse> handleStatus(ResponseStatusException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.valueOf(ex.getStatusCode().value());
        if (status == HttpStatus.FORBIDDEN) return build(status, "AUTHZ_FORBIDDEN", "Access denied", request, null);
        if (status == HttpStatus.NOT_FOUND) return build(HttpStatus.FORBIDDEN, "AUTHZ_FORBIDDEN", "Access denied", request, null);
        String code = status == HttpStatus.UNAUTHORIZED ? "AUTH_UNAUTHORIZED" : status.name();
        String msg = ex.getReason() != null ? ex.getReason() : status.getReasonPhrase();
        return build(status, code, msg, request, null);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleBadRequest(IllegalArgumentException ex, HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Bad request", request, null);
    }

    @ExceptionHandler(org.apache.kafka.common.errors.ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(Exception ex, HttpServletRequest request) {
        return build(HttpStatus.FORBIDDEN, "AUTHZ_FORBIDDEN", "Access denied", request, null);
    }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleDenied(Exception ex, HttpServletRequest request) {
        return build(HttpStatus.FORBIDDEN, "AUTHZ_FORBIDDEN", "Access denied", request, null);
    }

    @ExceptionHandler(org.springframework.security.core.AuthenticationException.class)
    public ResponseEntity<ErrorResponse> handleAuth(Exception ex, HttpServletRequest request) {
        return build(HttpStatus.UNAUTHORIZED, "AUTH_UNAUTHORIZED", "Authentication required", request, null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGeneric(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception", ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "An unexpected error occurred", request, null);
    }

    private ResponseEntity<ErrorResponse> grpc(HttpStatus status, String code, Status.Code grpcCode, HttpServletRequest request) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("grpcCode", grpcCode.name());
        return build(status, code, "Downstream service failure", request, details);
    }

    private String resolveField(HttpMessageNotReadableException ex) {
        String pathField = fieldFromCauseChain(ex);
        if (pathField != null) return pathField;
        String msg = String.valueOf(ex.getMessage()).toLowerCase();
        if (msg.contains("priority")) return "priority";
        if (msg.contains("expiresat") || msg.contains("expires at")) return "expiresAt";
        if (msg.contains("rolesallowed") || msg.contains("roles")) return "rolesAllowed";
        if (msg.contains("title")) return "title";
        if (msg.contains("content")) return "content";
        return "body";
    }

    private String fieldFromCauseChain(Throwable ex) {
        Throwable current = ex;
        int depth = 0;
        while (current != null && depth < 8) {
            String field = fieldFromPath(current);
            if (field != null) return field;
            current = current.getCause();
            depth++;
        }
        return null;
    }

    private String fieldFromPath(Throwable ex) {
        try {
            java.lang.reflect.Method pathMethod = ex.getClass().getMethod("getPath");
            Object path = pathMethod.invoke(ex);
            if (path instanceof List<?> refs && !refs.isEmpty()) {
                Object last = refs.get(refs.size() - 1);
                for (String candidate : new String[]{"getFieldName", "getPropertyName"}) {
                    try {
                        java.lang.reflect.Method nameMethod = last.getClass().getMethod(candidate);
                        Object name = nameMethod.invoke(last);
                        if (name instanceof String text && !text.isBlank()) return text;
                    } catch (ReflectiveOperationException ignored) {
                        continue;
                    }
                }
            }
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
        return null;
    }

    private ResponseEntity<ErrorResponse> build(HttpStatus status, String code, String message, HttpServletRequest request, Map<String, Object> details) {
        String correlationId = request.getHeader("X-Correlation-ID");
        if (correlationId == null || correlationId.isBlank()) correlationId = MDC.get("correlationId");
        if (correlationId == null || correlationId.isBlank()) correlationId = UUID.randomUUID().toString();
        ErrorResponse body = new ErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(), code, message, request.getRequestURI(), correlationId, details == null || details.isEmpty() ? null : details);
        ResponseEntity.BodyBuilder b = ResponseEntity.status(status).header("X-Correlation-ID", correlationId);
        if (status == HttpStatus.TOO_MANY_REQUESTS && details != null && details.get("retryAfterSeconds") instanceof Number n) b.header("Retry-After", String.valueOf(n.intValue()));
        return b.body(body);
    }
}
