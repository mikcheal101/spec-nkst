package com.mikkytrionze.churchmanagement.search.infrastructure.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * HYG-US3-MAG-011 wiring test. The shipped {@code application.yml} {@code search.*} block
 * is the live source; the Java field values below are documented fallbacks and must stay
 * identical to the shipped defaults.
 */
class SearchPropertiesDefaultsTest {

    @Test
    void javaFallbacksMatchShippedDefaults() {
        SearchProperties properties = new SearchProperties();

        assertEquals("http://127.0.0.1:9200", properties.getElasticsearch().getUrl());
        assertEquals(1000, properties.getElasticsearch().getConnectTimeoutMs());
        assertEquals(2000, properties.getElasticsearch().getSocketTimeoutMs());
        assertEquals(2000, properties.getElasticsearch().getRefreshWaitTimeoutMs());

        assertEquals("nkst", properties.getIndex().getPrefix());
        assertEquals("reindex-if-empty", properties.getIndex().getBootstrapMode());
        assertEquals(0, properties.getIndex().getReplicas());

        assertEquals(60000L, properties.getOutbox().getLeaseMs());
        assertEquals(100, properties.getOutbox().getBatchSize());
        assertEquals(8, properties.getOutbox().getMaxAttempts());
        assertEquals(1000L, properties.getOutbox().getPollMs());

        assertEquals(30000L, properties.getFallback().getCircuitOpenMs());
    }
}
