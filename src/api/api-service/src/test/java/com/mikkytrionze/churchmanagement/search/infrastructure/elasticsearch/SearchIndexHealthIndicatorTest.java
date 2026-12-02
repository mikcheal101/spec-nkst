package com.mikkytrionze.churchmanagement.search.infrastructure.elasticsearch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.cluster.ElasticsearchClusterClient;
import co.elastic.clients.transport.endpoints.BooleanResponse;
import co.elastic.clients.elasticsearch.indices.ElasticsearchIndicesClient;
import com.mikkytrionze.churchmanagement.search.infrastructure.config.SearchProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;

/** T017 - health indicator reports UP only when the cluster and both aliases are present. */
class SearchIndexHealthIndicatorTest {

    @SuppressWarnings("unchecked")
    private ObjectProvider<ElasticsearchClient> provider(ElasticsearchClient client) {
        ObjectProvider<ElasticsearchClient> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(client);
        return provider;
    }

    private SearchProperties properties() {
        SearchProperties properties = new SearchProperties();
        properties.getIndex().setPrefix("test");
        return properties;
    }

    @Test
    void missingClientReportsDown() {
        Health health = new SearchIndexHealthIndicator(provider(null), properties()).health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsEntry("reason", "Elasticsearch client is not configured");
    }

    @Test
    void reachableClusterWithBothAliasesReportsUp() throws java.io.IOException {
        ElasticsearchClient client = mock(ElasticsearchClient.class);
        ElasticsearchClusterClient cluster = mock(ElasticsearchClusterClient.class);
        ElasticsearchIndicesClient indices = mock(ElasticsearchIndicesClient.class);
        BooleanResponse exists = mock(BooleanResponse.class);
        when(client.cluster()).thenReturn(cluster);
        when(cluster.health()).thenReturn(null);
        when(client.indices()).thenReturn(indices);
        when(indices.existsAlias(any(java.util.function.Function.class))).thenReturn(exists);
        when(exists.value()).thenReturn(true);

        Health health = new SearchIndexHealthIndicator(provider(client), properties()).health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
        assertThat(health.getDetails()).containsEntry("cluster", "reachable");
    }

    @Test
    void missingAliasReportsDownWithTheAliasName() throws java.io.IOException {
        ElasticsearchClient client = mock(ElasticsearchClient.class);
        ElasticsearchClusterClient cluster = mock(ElasticsearchClusterClient.class);
        ElasticsearchIndicesClient indices = mock(ElasticsearchIndicesClient.class);
        BooleanResponse exists = mock(BooleanResponse.class);
        when(client.cluster()).thenReturn(cluster);
        when(cluster.health()).thenReturn(null);
        when(client.indices()).thenReturn(indices);
        when(indices.existsAlias(any(java.util.function.Function.class))).thenReturn(exists);
        when(exists.value()).thenReturn(false);

        Health health = new SearchIndexHealthIndicator(provider(client), properties()).health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsEntry("missingAlias", "test-churches-search");
    }

    @Test
    void clusterFailureReportsDownWithTheException() {
        ElasticsearchClient client = mock(ElasticsearchClient.class);
        when(client.cluster()).thenThrow(new IllegalStateException("unreachable"));

        Health health = new SearchIndexHealthIndicator(provider(client), properties()).health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsKey("error");
    }
}
