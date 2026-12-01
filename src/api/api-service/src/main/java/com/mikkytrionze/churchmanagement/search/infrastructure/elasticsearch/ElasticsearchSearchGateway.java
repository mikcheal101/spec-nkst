package com.mikkytrionze.churchmanagement.search.infrastructure.elasticsearch;

import co.elastic.clients.transport.rest5_client.low_level.Request;
import co.elastic.clients.transport.rest5_client.low_level.Response;
import co.elastic.clients.transport.rest5_client.low_level.Rest5Client;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.search.domain.SearchGateway;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchDocument;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchGroup;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchResult;
import com.mikkytrionze.churchmanagement.search.infrastructure.config.SearchProperties;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** T053 - Elasticsearch adapter using the derived read/write aliases. */
@Component
@RequiredArgsConstructor
public class ElasticsearchSearchGateway implements SearchGateway {

    private final Rest5Client rest5Client;
    private final SearchProperties properties;
    private final ChurchSearchQueryBuilder churchQueryBuilder;
    private final MemberSearchQueryBuilder memberQueryBuilder;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @Override
    public SearchGroup searchType(SearchQuery query,
                                  SearchEntityType type,
                                  Collection<Long> scopedIds,
                                  boolean unrestricted) {
        Map<String, Object> body = type == SearchEntityType.CHURCH
                ? churchQueryBuilder.build(query, scopedIds, unrestricted)
                : memberQueryBuilder.build(query, scopedIds, unrestricted);
        try {
            Request request = new Request("POST", "/" + type.readAlias(properties.getIndex().getPrefix()) + "/_search");
            request.setJsonEntity(objectMapper.writeValueAsString(body));
            Response response = rest5Client.performRequest(request);
            if (response.getStatusCode() >= 300) {
                throw new IllegalStateException("Elasticsearch search failed with HTTP " + response.getStatusCode());
            }
            return parse(type, query, response);
        } catch (IOException exception) {
            throw new IllegalStateException("Elasticsearch search failed", exception);
        }
    }

    private SearchGroup parse(SearchEntityType type, SearchQuery query, Response response) throws IOException {
        JsonNode root = objectMapper.readTree(response.getEntity().getContent());
        long total = root.path("hits").path("total").path("value").asLong(0);
        List<SearchResult> results = new ArrayList<>();
        for (JsonNode hit : root.path("hits").path("hits")) {
            long id = hit.path("_id").asLong(0);
            if (id > 0) {
                results.add(new SearchResult(type, id, null, null, null, null, List.of()));
            }
        }
        boolean hasMore = total > (long) (query.page() + 1) * query.limit();
        return new SearchGroup(type, label(type), total, hasMore, results);
    }

    @Override
    public void upsert(SearchDocument document) {
        Map<String, Object> source = new LinkedHashMap<>(document.fields());
        source.put("id", document.id());
        source.put("documentVersion", document.documentVersion());
        try {
            String alias = document.type().writeAlias(properties.getIndex().getPrefix());
            Request request = new Request("PUT", "/" + alias + "/_doc/" + document.id()
                    + "?version=" + document.documentVersion()
                    + "&version_type=external_gte&refresh=wait_for"
                    + "&timeout=" + properties.getElasticsearch().getRefreshWaitTimeoutMs() + "ms");
            request.setJsonEntity(objectMapper.writeValueAsString(source));
            Response response = rest5Client.performRequest(request);
            if (response.getStatusCode() == 409) {
                return;
            }
            if (response.getStatusCode() >= 300) {
                throw new IllegalStateException("Elasticsearch upsert failed with HTTP " + response.getStatusCode());
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Elasticsearch upsert failed", exception);
        }
    }

    @Override
    public void delete(SearchEntityType type, long id, long documentVersion) {
        try {
            String alias = type.writeAlias(properties.getIndex().getPrefix());
            Request request = new Request("DELETE", "/" + alias + "/_doc/" + id
                    + "?version=" + documentVersion + "&version_type=external_gte");
            Response response = rest5Client.performRequest(request);
            if (response.getStatusCode() == 404) {
                return;
            }
            if (response.getStatusCode() >= 300) {
                throw new IllegalStateException("Elasticsearch delete failed with HTTP " + response.getStatusCode());
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Elasticsearch delete failed", exception);
        }
    }

    @Override
    public boolean isAvailable() {
        try {
            Response response = rest5Client.performRequest(new Request("HEAD", "/_cluster/health"));
            return response.getStatusCode() == 200;
        } catch (IOException exception) {
            return false;
        }
    }

    private String label(SearchEntityType type) {
        return type == SearchEntityType.CHURCH ? "Churches" : "People";
    }
}
