package com.mikkytrionze.churchmanagement.search.infrastructure.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Typed binding for the {@code search.*} configuration block. */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "search")
public class SearchProperties {

    private Elasticsearch elasticsearch = new Elasticsearch();
    private Index index = new Index();
    private Outbox outbox = new Outbox();
    private Fallback fallback = new Fallback();

    @Getter
    @Setter
    public static class Elasticsearch {
        private String url = "http://127.0.0.1:9200";
        private String username = "";
        private String password = "";
        private int connectTimeoutMs = 1000;
        private int socketTimeoutMs = 2000;
        private int refreshWaitTimeoutMs = 2000;
    }

    @Getter
    @Setter
    public static class Index {
        private String prefix = "nkst";
        private String bootstrapMode = "reindex-if-empty";
        private int replicas = 0;
    }

    @Getter
    @Setter
    public static class Outbox {
        private long leaseMs = 60000;
        private int batchSize = 100;
        private int maxAttempts = 8;
        private long pollMs = 1000;
    }

    @Getter
    @Setter
    public static class Fallback {
        private long circuitOpenMs = 30000;
    }
}
