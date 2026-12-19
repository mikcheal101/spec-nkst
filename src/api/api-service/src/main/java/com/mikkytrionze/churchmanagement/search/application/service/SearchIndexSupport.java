package com.mikkytrionze.churchmanagement.search.application.service;

import co.elastic.clients.transport.rest5_client.low_level.Request;
import co.elastic.clients.transport.rest5_client.low_level.Response;
import co.elastic.clients.transport.rest5_client.low_level.Rest5Client;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchDocument;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.infrastructure.config.SearchProperties;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;

/**
 * T012 - low-level Elasticsearch index operations used by the reindex orchestration.
 * Keeps request shaping and index-version discovery out of the service.
 */
public class SearchIndexSupport {

    private static final int INITIAL_VERSION = 1;
    private static final Pattern VERSION_SUFFIX = Pattern.compile("-v(\\d+)$");

    private final Rest5Client rest5Client;
    private final SearchProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    public SearchIndexSupport(Rest5Client rest5Client, SearchProperties properties) {
        this.rest5Client = rest5Client;
        this.properties = properties;
    }

    public void appendBulk(StringBuilder bulk, String index, SearchDocument document) throws IOException {
        bulk.append("{\"index\":{\"_index\":\"").append(index)
                .append("\",\"_id\":\"").append(document.id())
                .append("\",\"version\":").append(document.documentVersion())
                .append(",\"version_type\":\"external_gte\"}}\n");
        bulk.append(objectMapper.writeValueAsString(document.fields())).append('\n');
    }

    public void executeBulk(String body) throws IOException {
        if (body.isEmpty()) {
            return;
        }
        Request request = new Request("POST", "/_bulk");
        request.setJsonEntity(body);
        Response response = rest5Client.performRequest(request);
        if (response.getStatusCode() >= 300) {
            throw new IOException("Bulk reindex failed with HTTP " + response.getStatusCode());
        }
        JsonNode result = objectMapper.readTree(response.getEntity().getContent());
        if (result.path("errors").asBoolean(false)) {
            throw new IOException("Bulk reindex reported item errors");
        }
    }

    public void createIndex(SearchEntityType type, String index) throws IOException {
        Request request = new Request("PUT", "/" + index);
        request.setJsonEntity(mappingFor(type));
        Response response = rest5Client.performRequest(request);
        if (response.getStatusCode() >= 300) {
            throw new IOException("Failed to create reindex target " + index);
        }
    }

    /**
     * Select a fresh physical index version so a repeat reindex can never delete the index
     * currently serving the read/write aliases. The previous index remains available for rollback.
     */
    public int nextVersion(SearchEntityType type) throws IOException {
        String pattern = properties.getIndex().getPrefix() + "-" + type.aliasSuffix() + "-v*";
        Request request = new Request("GET", "/_cat/indices/" + pattern + "?format=json&h=index");
        Response response = rest5Client.performRequest(request);
        if (response.getStatusCode() >= 300 || response.getEntity() == null) {
            return INITIAL_VERSION + 1;
        }
        JsonNode indices = objectMapper.readTree(response.getEntity().getContent());
        int highest = INITIAL_VERSION;
        for (JsonNode item : indices) {
            Matcher matcher = VERSION_SUFFIX.matcher(item.path("index").asText(""));
            if (matcher.find()) {
                highest = Math.max(highest, Integer.parseInt(matcher.group(1)));
            }
        }
        return highest + 1;
    }

    public void deleteIfExists(String index) throws IOException {
        Response response = rest5Client.performRequest(new Request("HEAD", "/" + index));
        if (response.getStatusCode() == 200) {
            rest5Client.performRequest(new Request("DELETE", "/" + index));
        }
    }

    public void swapAliases(SearchEntityType type, String newIndex) throws IOException {
        String prefix = properties.getIndex().getPrefix();
        String readAlias = type.readAlias(prefix);
        String writeAlias = type.writeAlias(prefix);
        // Elasticsearch requires an index (or wildcard) on every remove action; an
        // alias-only remove is rejected with "action requires an index". The
        // wildcard detaches the aliases from whichever physical index currently
        // owns them, then the same atomic request points them at the new index.
        String body = "{\"actions\":["
                + "{\"remove\":{\"index\":\"*\",\"alias\":\"" + readAlias + "\"}},"
                + "{\"remove\":{\"index\":\"*\",\"alias\":\"" + writeAlias + "\"}},"
                + "{\"add\":{\"index\":\"" + newIndex + "\",\"alias\":\"" + readAlias
                + "\",\"is_write_index\":false}},"
                + "{\"add\":{\"index\":\"" + newIndex + "\",\"alias\":\"" + writeAlias
                + "\",\"is_write_index\":true}}"
                + "]}";
        Request request = new Request("POST", "/_aliases");
        request.setJsonEntity(body);
        Response response = rest5Client.performRequest(request);
        if (response.getStatusCode() >= 300) {
            throw new IOException("Failed to swap aliases for " + type);
        }
    }

    public long version(LocalDateTime primary, LocalDateTime fallback) {
        LocalDateTime value = primary != null ? primary : fallback;
        return value == null ? System.currentTimeMillis() : value.toInstant(ZoneOffset.UTC).toEpochMilli();
    }

    private String mappingFor(SearchEntityType type) throws IOException {
        String resource = type == SearchEntityType.CHURCH
                ? "elasticsearch/mappings/churches-v1.json"
                : "elasticsearch/mappings/members-v1.json";
        try (InputStream input = new ClassPathResource(resource).getInputStream()) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
