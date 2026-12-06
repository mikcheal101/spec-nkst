package com.mikkytrionze.announcement.security;

import org.springframework.http.HttpHeaders;

/**
 * Single definition for authorization header handling on every S1 path.
 * The header name reuses the Spring framework constant. The scheme prefix and
 * its length derive from one literal, so parsing can never drift per call site.
 */
public final class AuthHeaders {

    /** Value of the authorization header scheme, including the trailing space. */
    public static final String BEARER_PREFIX = "Bearer ";

    /** Length of {@link #BEARER_PREFIX}, used as the token substring offset. */
    public static final int BEARER_PREFIX_LENGTH = BEARER_PREFIX.length();

    /** Name of the HTTP header carrying the bearer token. */
    public static final String AUTHORIZATION = HttpHeaders.AUTHORIZATION;

    private AuthHeaders() {
    }
}
