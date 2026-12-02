package com.mikkytrionze.churchmanagement.search.infrastructure.elasticsearch;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.json.jackson.JacksonJsonpMapper;
import co.elastic.clients.transport.rest5_client.Rest5ClientTransport;
import co.elastic.clients.transport.rest5_client.low_level.Rest5Client;
import co.elastic.clients.transport.rest5_client.low_level.Rest5ClientBuilder;
import com.mikkytrionze.churchmanagement.search.infrastructure.config.SearchProperties;
import java.net.URI;
import org.apache.hc.client5.http.auth.AuthScope;
import org.apache.hc.client5.http.auth.UsernamePasswordCredentials;
import org.apache.hc.client5.http.impl.auth.BasicCredentialsProvider;
import org.apache.hc.core5.util.Timeout;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/**
 * T014 - Elasticsearch client configuration.
 *
 * <p>The client is built lazily against the configured URL and never opens a connection during
 * bean creation, so an unreachable Elasticsearch cannot prevent application startup. Spring Data
 * Elasticsearch repositories remain disabled; only the low-level {@link ElasticsearchClient} is
 * used by the search adapters.</p>
 */
@Configuration
public class ElasticsearchClientConfig {

    @Bean(destroyMethod = "close")
    public Rest5Client searchRest5Client(SearchProperties properties) {
        SearchProperties.Elasticsearch elasticsearch = properties.getElasticsearch();
        Rest5ClientBuilder builder = Rest5Client.builder(URI.create(elasticsearch.getUrl()));
        builder.setRequestConfigCallback(requestConfig -> requestConfig
                .setConnectionRequestTimeout(Timeout.ofMilliseconds(elasticsearch.getConnectTimeoutMs()))
                .setResponseTimeout(Timeout.ofMilliseconds(elasticsearch.getSocketTimeoutMs())));

        if (StringUtils.hasText(elasticsearch.getUsername())) {
            BasicCredentialsProvider credentials = new BasicCredentialsProvider();
            credentials.setCredentials(
                    new AuthScope(null, -1),
                    new UsernamePasswordCredentials(
                            elasticsearch.getUsername(),
                            elasticsearch.getPassword() == null ? new char[0] : elasticsearch.getPassword().toCharArray()));
            builder.setHttpClientConfigCallback(httpClient -> httpClient.setDefaultCredentialsProvider(credentials));
        }
        return builder.build();
    }

    @Bean
    public ElasticsearchClient elasticsearchClient(Rest5Client searchRest5Client) {
        return new ElasticsearchClient(new Rest5ClientTransport(searchRest5Client, new JacksonJsonpMapper()));
    }
}
