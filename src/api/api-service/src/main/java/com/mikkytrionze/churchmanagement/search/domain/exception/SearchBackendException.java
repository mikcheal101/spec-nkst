package com.mikkytrionze.churchmanagement.search.domain.exception;

/**
 * Classifies an Elasticsearch transport failure so the circuit breaker only reacts to backend
 * outages. Client errors (4xx) mean the request is invalid, not that Elasticsearch is down.
 */
public class SearchBackendException extends RuntimeException {

    public enum Kind {
        CLIENT_ERROR,
        SERVER_ERROR,
        IO
    }

    private final Kind kind;
    private final int status;

    public SearchBackendException(Kind kind, int status, String message) {
        super(message);
        this.kind = kind;
        this.status = status;
    }

    public SearchBackendException(Kind kind, int status, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
        this.status = status;
    }

    public Kind kind() {
        return kind;
    }

    public int status() {
        return status;
    }

    public boolean isClientError() {
        return kind == Kind.CLIENT_ERROR;
    }
}
