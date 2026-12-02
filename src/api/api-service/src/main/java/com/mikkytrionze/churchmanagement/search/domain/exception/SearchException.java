package com.mikkytrionze.churchmanagement.search.domain.exception;

/** Domain exception for search validation, authorization, and availability failures. */
public class SearchException extends RuntimeException {

    private final SearchErrorCode code;

    public SearchException(SearchErrorCode code) {
        this(code, code.defaultMessage());
    }

    public SearchException(SearchErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public SearchErrorCode getCode() {
        return code;
    }
}
