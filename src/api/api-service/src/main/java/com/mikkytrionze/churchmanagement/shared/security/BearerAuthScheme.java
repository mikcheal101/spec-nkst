package com.mikkytrionze.churchmanagement.shared.security;

/**
 * Single definition of the bearer-scheme parsing shared by the JWT filter and the
 * metrics-scrape filter (HYG-US3-MAG-014). The length is derived from the prefix so the
 * two can never disagree.
 */
public final class BearerAuthScheme {

    private BearerAuthScheme() {}

    public static final String BEARER_PREFIX = "Bearer ";

    public static final int BEARER_PREFIX_LENGTH = BEARER_PREFIX.length();
}
