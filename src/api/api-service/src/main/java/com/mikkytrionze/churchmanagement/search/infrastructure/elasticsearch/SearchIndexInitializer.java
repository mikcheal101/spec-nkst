package com.mikkytrionze.churchmanagement.search.infrastructure.elasticsearch;

import co.elastic.clients.transport.rest5_client.low_level.Request;
import co.elastic.clients.transport.rest5_client.low_level.Response;
import co.elastic.clients.transport.rest5_client.low_level.Rest5Client;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.application.service.SearchReindexService;
import com.mikkytrionze.churchmanagement.search.infrastructure.config.SearchProperties;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * T015 - creates the derived indices and read/write aliases when absent. Runs after the context is
 * ready so an unavailable Elasticsearch never blocks startup; an existing mapping is never mutated.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SearchIndexInitializer {

    private static final int MAPPING_VERSION = 1;
    private static final String CHURCHES_MAPPING = "elasticsearch/mappings/churches-v1.json";
    private static final String MEMBERS_MAPPING = "elasticsearch/mappings/members-v1.json";

    private final Rest5Client rest5Client;
    private final SearchProperties properties;
    private final com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository churchRepository;
    private final SearchReindexService reindexService;

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        initialize();
    }

    public void initialize() {
        try {
            for (SearchEntityType type : SearchEntityType.values()) {
                String index = type.physicalIndex(properties.getIndex().getPrefix(), MAPPING_VERSION);
                if (!indexExists(index)) {
                    createIndex(index, mappingFor(type));
                    applyReplicaSetting(index);
                    log.info("Created derived search index {}", index);
                }
                ensureAliases(index, type);
            }
            applyBootstrapMode();
        } catch (IOException exception) {
            log.warn("Search index bootstrap skipped because Elasticsearch is unreachable: {}",
                    exception.getMessage());
        } catch (RuntimeException exception) {
            log.error("Search index bootstrap failed; search may serve partial or empty results",
                    exception);
        }
    }

    private boolean indexExists(String index) throws IOException {
        Response response = rest5Client.performRequest(new Request("HEAD", "/" + index));
        return response.getStatusCode() == 200;
    }

    private void createIndex(String index, String body) throws IOException {
        Request request = new Request("PUT", "/" + index);
        request.setJsonEntity(body);
        Response response = rest5Client.performRequest(request);
        if (response.getStatusCode() >= 300) {
            throw new IOException("Failed to create " + index + ": HTTP " + response.getStatusCode());
        }
    }

    private void applyReplicaSetting(String index) throws IOException {
        int replicas = properties.getIndex().getReplicas();
        if (replicas <= 0) {
            return;
        }
        Request request = new Request("PUT", "/" + index + "/_settings");
        request.setJsonEntity("{\"index\":{\"number_of_replicas\":" + replicas + "}}");
        rest5Client.performRequest(request);
    }

    private void ensureAliases(String index, SearchEntityType type) throws IOException {
        String readAlias = type.readAlias(properties.getIndex().getPrefix());
        String writeAlias = type.writeAlias(properties.getIndex().getPrefix());
        StringBuilder actions = new StringBuilder("{\"actions\":[");
        boolean first = true;
        for (String alias : new String[] {readAlias, writeAlias}) {
            if (!aliasExists(alias)) {
                if (!first) {
                    actions.append(',');
                }
                actions.append("{\"add\":{\"index\":\"").append(index).append("\",\"alias\":\"").append(alias).append("\"}}");
                first = false;
            }
        }
        actions.append("]}");
        if (first) {
            return;
        }
        Request request = new Request("POST", "/_aliases");
        request.setJsonEntity(actions.toString());
        Response response = rest5Client.performRequest(request);
        if (response.getStatusCode() >= 300) {
            throw new IOException("Failed to create aliases for " + index + ": HTTP " + response.getStatusCode());
        }
    }

    private boolean aliasExists(String alias) throws IOException {
        Response response = rest5Client.performRequest(new Request("HEAD", "/_alias/" + alias));
        return response.getStatusCode() == 200;
    }

    private String mappingFor(SearchEntityType type) throws IOException {
        String resource = type == SearchEntityType.CHURCH ? CHURCHES_MAPPING : MEMBERS_MAPPING;
        try (InputStream input = new ClassPathResource(resource).getInputStream()) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** T068 - optional startup rebuild controlled by {@code search.index.bootstrap-mode}. */
    private void applyBootstrapMode() {
        String mode = properties.getIndex().getBootstrapMode();
        if (mode == null) {
            return;
        }
        if ("reindex".equalsIgnoreCase(mode)) {
            reindexService.reindex(null, false);
            return;
        }
        if ("reindex-if-empty".equalsIgnoreCase(mode) && churchSearchIsEmpty() && churchRepository.countByDeletedFalse() > 0) {
            reindexService.reindex(null, false);
        }
    }

    private boolean churchSearchIsEmpty() {
        try {
            String alias = SearchEntityType.CHURCH.readAlias(properties.getIndex().getPrefix());
            Response response = rest5Client.performRequest(new Request("GET", "/" + alias + "/_count"));
            if (response.getStatusCode() >= 300 || response.getEntity() == null) {
                return false;
            }
            String body = new String(response.getEntity().getContent().readAllBytes(), StandardCharsets.UTF_8);
            return body.replaceAll("\\s", "").contains("\"count\":0");
        } catch (IOException exception) {
            return false;
        }
    }
}
