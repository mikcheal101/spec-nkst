package com.mikkytrionze.churchmanagement.search.domain.exception;

import org.springframework.http.HttpStatus;

/** Stable search error codes and their HTTP mapping (data-model.md §3.3). */
public enum SearchErrorCode {
    INVALID_QUERY(HttpStatus.BAD_REQUEST, "A non-blank query is required"),
    QUERY_TOO_LONG(HttpStatus.BAD_REQUEST, "The query must be 200 characters or fewer"),
    INVALID_RESULT_TYPE(HttpStatus.BAD_REQUEST, "Unknown search result type"),
    INVALID_LIMIT(HttpStatus.BAD_REQUEST, "limit must be between 1 and 50"),
    AUTHZ_FORBIDDEN(HttpStatus.FORBIDDEN, "Access denied"),
    REINDEX_IN_PROGRESS(HttpStatus.CONFLICT, "A reindex is already running"),
    SEARCH_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Search is temporarily unavailable");

    private final HttpStatus status;
    private final String defaultMessage;

    SearchErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
