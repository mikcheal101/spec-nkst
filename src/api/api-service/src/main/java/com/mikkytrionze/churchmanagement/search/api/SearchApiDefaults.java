package com.mikkytrionze.churchmanagement.search.api;

/**
 * Single-definition API contract defaults for the global search endpoint
 * (HYG-US3-MAG-001). These defaults are observable contract facts, so they stay in code
 * as named constants; the contract suite pins the identical defaults.
 */
public final class SearchApiDefaults {

    private SearchApiDefaults() {}

    public static final String DEFAULT_LIMIT = "5";

    public static final String DEFAULT_PAGE = "0";

    public static final String DEFAULT_INCLUDE_EMPTY = "false";
}
