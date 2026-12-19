package com.mikkytrionze.announcement.shared.exception;

import static org.assertj.core.api.Assertions.assertThat;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * T199 - branch coverage for the gRPC status matrix, the field-name inference
 * from malformed bodies, and the reflective cause-chain walk.
 */
class GlobalExceptionHandlerCauseChainTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final MockHttpServletRequest request = new MockHttpServletRequest();

    private HttpMessageNotReadableException unreadable(String message, Throwable cause) {
        HttpMessageNotReadableException exception = new HttpMessageNotReadableException(message,
                new MockHttpInputMessage(new byte[0]));
        if (cause != null) {
            exception.initCause(cause);
        }
        return exception;
    }

    private Object fieldOf(String message, Throwable cause) {
        ResponseEntity<ErrorResponse> response = handler.handleNotReadable(unreadable(message, cause), request);
        Map<?, ?> details = (Map<?, ?>) response.getBody().details();
        List<?> fieldErrors = (List<?>) details.get("fieldErrors");
        return ((Map<?, ?>) fieldErrors.get(0)).get("field");
    }

    @Test
    void grpcStatusesMapToTheirHttpCodes() {
        request.addHeader("X-Correlation-ID", "cid-grpc");
        assertThat(handler.handleGrpc(new StatusRuntimeException(Status.INVALID_ARGUMENT), request)
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(handler.handleGrpc(new StatusRuntimeException(Status.NOT_FOUND), request)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(handler.handleGrpc(new StatusRuntimeException(Status.PERMISSION_DENIED), request)
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(handler.handleGrpc(new StatusRuntimeException(Status.UNAUTHENTICATED), request)
                .getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(handler.handleGrpc(new StatusRuntimeException(Status.ALREADY_EXISTS), request)
                .getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        ResponseEntity<ErrorResponse> unavailable =
                handler.handleGrpc(new StatusRuntimeException(Status.UNKNOWN), request);
        assertThat(unavailable.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(unavailable.getBody().details()).containsKey("grpcCode");
        assertThat(unavailable.getBody().correlationId()).isEqualTo("cid-grpc");
    }

    @Test
    void fieldIsInferredFromTheMessageWhenNoPathExists() {
        assertThat(fieldOf("priority must be set", null)).isEqualTo("priority");
        assertThat(fieldOf("bad expiresAt", null)).isEqualTo("expiresAt");
        assertThat(fieldOf("expires at is in the past", null)).isEqualTo("expiresAt");
        assertThat(fieldOf("rolesAllowed invalid", null)).isEqualTo("rolesAllowed");
        assertThat(fieldOf("title too long", null)).isEqualTo("title");
        assertThat(fieldOf("content missing", null)).isEqualTo("content");
        assertThat(fieldOf("something else", null)).isEqualTo("body");
    }

    /** One path reference exposing a field name. */
    public static final class FieldRef {
        public String getFieldName() {
            return "churchId";
        }
    }

    /** One path reference exposing only the property-name accessor. */
    public static final class PropertyRef {
        public String getPropertyName() {
            return "priority";
        }
    }

    /** Exception carrying a non-empty path, like a Jackson mapping exception. */
    public static final class PathAwareException extends RuntimeException {
        private final List<?> path;

        PathAwareException(List<?> path) {
            this.path = path;
        }

        public List<?> getPath() {
            return path;
        }
    }

    @Test
    void pathFieldWinsOverTheMessage() {
        assertThat(fieldOf("opaque", new PathAwareException(List.of(new FieldRef()))))
                .isEqualTo("churchId");
        assertThat(fieldOf("opaque", new PathAwareException(List.of(new PropertyRef()))))
                .isEqualTo("priority");
    }

    @Test
    void emptyPathFallsThroughToTheMessage() {
        assertThat(fieldOf("title bad", new PathAwareException(List.of()))).isEqualTo("title");
    }

    @Test
    void deepCauseChainStopsAtTheDepthBound() {
        Throwable chain = new IllegalStateException("root");
        for (int level = 0; level < 12; level++) {
            chain = new IllegalStateException("level " + level, chain);
        }
        assertThat(fieldOf("opaque", chain)).isEqualTo("body");
    }

    /**
     * A cyclic cause chain would spin forever without the depth bound, so the
     * timeout turns a removed bound into a failure instead of a hung suite.
     */
    @Test
    @org.junit.jupiter.api.Timeout(value = 5,
            threadMode = org.junit.jupiter.api.Timeout.ThreadMode.SEPARATE_THREAD)
    void cyclicCauseChainStillReturnsTheOpaqueBody() {
        Throwable first = new IllegalStateException("first");
        Throwable second = new IllegalStateException("second");
        first.initCause(second);
        second.initCause(first);

        assertThat(fieldOf("opaque", first)).isEqualTo("body");
    }
}
