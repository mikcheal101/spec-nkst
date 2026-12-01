package com.mikkytrionze.churchmanagement.search.infrastructure.elasticsearch;

import static org.assertj.core.api.Assertions.assertThat;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.transport.rest5_client.low_level.Rest5Client;
import com.mikkytrionze.churchmanagement.search.infrastructure.config.SearchProperties;
import org.junit.jupiter.api.Test;

/** T014 - client construction stays lazy and supports optional basic credentials. */
class ElasticsearchClientConfigTest {

    private final ElasticsearchClientConfig config = new ElasticsearchClientConfig();

    @Test
    void buildsAClientWithoutCredentials() throws java.io.IOException {
        SearchProperties properties = new SearchProperties();

        try (Rest5Client client = config.searchRest5Client(properties)) {
            assertThat(client).isNotNull();
        }
    }

    @Test
    void buildsAClientWithCredentialsAndNullPassword() throws java.io.IOException {
        SearchProperties properties = new SearchProperties();
        properties.getElasticsearch().setUsername("elastic");
        properties.getElasticsearch().setPassword(null);

        try (Rest5Client client = config.searchRest5Client(properties)) {
            assertThat(client).isNotNull();
        }
    }

    @Test
    void buildsAClientWithCredentialsAndPassword() throws java.io.IOException {
        SearchProperties properties = new SearchProperties();
        properties.getElasticsearch().setUsername("elastic");
        properties.getElasticsearch().setPassword("secret");

        try (Rest5Client client = config.searchRest5Client(properties)) {
            assertThat(client).isNotNull();
            assertThat(config.elasticsearchClient(client)).isInstanceOf(ElasticsearchClient.class);
        }
    }
}
