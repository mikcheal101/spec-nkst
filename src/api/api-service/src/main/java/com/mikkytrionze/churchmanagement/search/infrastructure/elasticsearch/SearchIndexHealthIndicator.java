package com.mikkytrionze.churchmanagement.search.infrastructure.elasticsearch;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.infrastructure.config.SearchProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * T017 - reports {@code searchIndexHealth}. The indicator is UP only when the cluster is reachable
 * and both read aliases exist. An absent client or unreachable cluster reports DOWN without
 * failing application startup.
 */
@Component("searchIndexHealth")
@RequiredArgsConstructor
public class SearchIndexHealthIndicator implements HealthIndicator {

    private final ObjectProvider<ElasticsearchClient> clientProvider;
    private final SearchProperties properties;

    @Override
    public Health health() {
        ElasticsearchClient client = clientProvider.getIfAvailable();
        if (client == null) {
            return Health.down().withDetail("reason", "Elasticsearch client is not configured").build();
        }
        try {
            client.cluster().health();
            for (SearchEntityType type : SearchEntityType.values()) {
                String alias = type.readAlias(properties.getIndex().getPrefix());
                boolean exists = client.indices().existsAlias(request -> request.name(alias)).value();
                if (!exists) {
                    return Health.down().withDetail("missingAlias", alias).build();
                }
            }
            return Health.up().withDetail("cluster", "reachable").build();
        } catch (Exception exception) {
            return Health.down(exception).build();
        }
    }
}
