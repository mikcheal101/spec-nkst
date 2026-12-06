package com.mikkytrionze.churchmanagement.search.infrastructure.elasticsearch;

/**
 * Single definition of the Elasticsearch expansion bound shared by the church and member
 * search query builders (HYG-US3-MAG-009).
 */
public final class ElasticsearchQueryConstants {

    private ElasticsearchQueryConstants() {}

    public static final int MAX_EXPANSIONS = 20;
}
