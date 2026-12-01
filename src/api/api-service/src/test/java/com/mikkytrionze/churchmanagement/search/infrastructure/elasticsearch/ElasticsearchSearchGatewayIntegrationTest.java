package com.mikkytrionze.churchmanagement.search.infrastructure.elasticsearch;

import static org.assertj.core.api.Assertions.assertThat;

import co.elastic.clients.transport.rest5_client.low_level.Request;
import co.elastic.clients.transport.rest5_client.low_level.Response;
import co.elastic.clients.transport.rest5_client.low_level.Rest5Client;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchDocument;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchGroup;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import com.mikkytrionze.churchmanagement.search.infrastructure.config.SearchProperties;
import com.mikkytrionze.churchmanagement.search.support.SearchIntegrationTestSupport;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** T040 - real Elasticsearch 9 index, alias, upsert, and prefix behavior. */
class ElasticsearchSearchGatewayIntegrationTest {

    private static Rest5Client client;
    private static ElasticsearchSearchGateway gateway;
    private static SearchProperties properties;

    @BeforeAll
    static void setUp() throws Exception {
        SearchIntegrationTestSupport.assumeDockerAvailable();
        properties = new SearchProperties();
        properties.getIndex().setPrefix("it");
        client = Rest5Client.builder(URI.create(SearchIntegrationTestSupport.elasticsearchUrl())).build();
        gateway = new ElasticsearchSearchGateway(client, properties,
                new ChurchSearchQueryBuilder(), new MemberSearchQueryBuilder());
        createIndexWithAliases("it-churches-v1", "churches-v1.json", "it-churches-search", "it-churches-write");
        createIndexWithAliases("it-members-v1", "members-v1.json", "it-members-search", "it-members-write");
    }

    @AfterAll
    static void tearDown() throws Exception {
        if (client != null) {
            SearchIntegrationTestSupport.deleteIndices("it-churches-v1", "it-members-v1");
            client.close();
        }
    }

    private static void createIndexWithAliases(String index, String mapping, String read, String write) throws Exception {
        String json = new String(
                ElasticsearchSearchGatewayIntegrationTest.class.getClassLoader()
                        .getResourceAsStream("elasticsearch/mappings/" + mapping).readAllBytes(),
                StandardCharsets.UTF_8);
        Request create = new Request("PUT", "/" + index);
        create.setJsonEntity(json);
        client.performRequest(create);
        Request aliases = new Request("POST", "/_aliases");
        aliases.setJsonEntity("{\"actions\":[{\"add\":{\"index\":\"" + index + "\",\"alias\":\"" + read + "\"}},"
                + "{\"add\":{\"index\":\"" + index + "\",\"alias\":\"" + write + "\"}}]}");
        client.performRequest(aliases);
    }

    @Test
    void upsertsAndFindsByPrefixWithinTheScopedFilter() throws Exception {
        gateway.upsert(new SearchDocument(SearchEntityType.CHURCH, 1L, Map.of(
                "id", 1L, "name", "Grace Chapel", "address", "1 Way", "status", "ACTIVE",
                "churchType", "PARENT", "pathIds", java.util.List.of(), "updatedAt", 1L,
                "documentVersion", 1L), 1L));

        SearchQuery query = new SearchQuery("gra", "gra", "gra", Set.of(SearchEntityType.CHURCH), 5, 0, false);
        SearchGroup group = gateway.searchType(query, SearchEntityType.CHURCH, Set.of(1L), false);

        assertThat(group.total()).isGreaterThanOrEqualTo(1);
        assertThat(group.results()).extracting(result -> result.id()).contains(1L);
    }

    @Test
    void ignoresAStaleVersionAndDeletesAreIdempotent() throws Exception {
        gateway.upsert(new SearchDocument(SearchEntityType.CHURCH, 2L, Map.of(
                "id", 2L, "name", "Hope Center", "address", "2 Way", "status", "ACTIVE",
                "churchType", "PARENT", "pathIds", java.util.List.of(), "updatedAt", 2L,
                "documentVersion", 5L), 5L));

        gateway.upsert(new SearchDocument(SearchEntityType.CHURCH, 2L, Map.of(
                "id", 2L, "name", "Stale Name", "address", "2 Way", "status", "ACTIVE",
                "churchType", "PARENT", "pathIds", java.util.List.of(), "updatedAt", 1L,
                "documentVersion", 1L), 1L));

        SearchQuery query = new SearchQuery("hope", "hope", "hope", Set.of(SearchEntityType.CHURCH), 5, 0, false);
        SearchGroup group = gateway.searchType(query, SearchEntityType.CHURCH, Set.of(2L), false);
        assertThat(group.total()).isGreaterThanOrEqualTo(1);

        gateway.delete(SearchEntityType.CHURCH, 2L, 6L);
        gateway.delete(SearchEntityType.CHURCH, 2L, 6L);
        Response health = client.performRequest(new Request("GET", "/_cluster/health"));
        assertThat(health.getStatusCode()).isEqualTo(200);
    }
}
