package com.mikkytrionze.churchmanagement.search.application.service;

import co.elastic.clients.transport.rest5_client.low_level.Request;
import co.elastic.clients.transport.rest5_client.low_level.Response;
import co.elastic.clients.transport.rest5_client.low_level.Rest5Client;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.search.api.response.SearchReindexResponse;
import com.mikkytrionze.churchmanagement.search.application.SearchDocumentFactory;
import com.mikkytrionze.churchmanagement.search.application.SearchRoleFacetResolver;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchErrorCode;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchException;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchDocument;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.infrastructure.config.SearchProperties;
import com.mikkytrionze.churchmanagement.search.infrastructure.observability.SearchMetrics;
import com.mikkytrionze.churchmanagement.search.infrastructure.persistence.SearchIndexOutboxRepository;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * T066 - rebuilds a versioned physical index from MySQL and swaps aliases atomically. The rebuild
 * uses keyset pagination, holds a database advisory lease so replicas cannot reindex concurrently,
 * and replays outbox rows created during the snapshot after the alias swap.
 */
@Slf4j
@Service
public class SearchReindexService {

    private static final int BATCH_SIZE = 1000;
    private static final int INITIAL_VERSION = 1;
    private static final String ADVISORY_LOCK = "nkst_search_reindex";

    private final Rest5Client rest5Client;
    private final SearchProperties properties;
    private final ChurchRepository churchRepository;
    private final MemberRepository memberRepository;
    private final SearchDocumentFactory documentFactory;
    private final SearchRoleFacetResolver roleFacetResolver;
    private final SearchMetrics metrics;
    private final SearchIndexOutboxRepository outboxRepository;
    private final ObjectProvider<JdbcTemplate> jdbcProvider;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean advisoryLocked = new AtomicBoolean(false);

    public SearchReindexService(Rest5Client rest5Client,
                                SearchProperties properties,
                                ChurchRepository churchRepository,
                                MemberRepository memberRepository,
                                SearchDocumentFactory documentFactory,
                                SearchRoleFacetResolver roleFacetResolver,
                                SearchMetrics metrics,
                                SearchIndexOutboxRepository outboxRepository,
                                ObjectProvider<JdbcTemplate> jdbcProvider) {
        this.rest5Client = rest5Client;
        this.properties = properties;
        this.churchRepository = churchRepository;
        this.memberRepository = memberRepository;
        this.documentFactory = documentFactory;
        this.roleFacetResolver = roleFacetResolver;
        this.metrics = metrics;
        this.outboxRepository = outboxRepository;
        this.jdbcProvider = jdbcProvider;
    }

    public SearchReindexResponse reindex(List<SearchEntityType> requestedTypes, boolean dryRun) {
        if (!acquireLease()) {
            throw new SearchException(SearchErrorCode.REINDEX_IN_PROGRESS);
        }
        Instant startedAt = Instant.now();
        long started = System.nanoTime();
        List<SearchEntityType> types = requestedTypes == null || requestedTypes.isEmpty()
                ? List.of(SearchEntityType.values())
                : requestedTypes;
        Map<String, Long> indexedCounts = new LinkedHashMap<>();
        try {
            for (SearchEntityType type : types) {
                indexedCounts.put(type.name(), rebuild(type, dryRun));
            }
            if (!dryRun) {
                int replayed = outboxRepository.requeueCreatedSince(startedAt);
                if (replayed > 0) {
                    log.info("Re-queued {} search outbox rows committed during reindex", replayed);
                }
            }
            metrics.recordReindexDuration(Duration.ofNanos(System.nanoTime() - started));
            return new SearchReindexResponse(true, types.stream().map(Enum::name).toList(),
                    dryRun, startedAt, Instant.now(), Map.copyOf(indexedCounts));
        } finally {
            releaseLease();
        }
    }

    public boolean isRunning() {
        return running.get();
    }

    private boolean acquireLease() {
        JdbcTemplate jdbc = jdbcProvider == null ? null : jdbcProvider.getIfAvailable();
        if (jdbc == null) {
            return running.compareAndSet(false, true);
        }
        try {
            Integer acquired = jdbc.queryForObject("SELECT GET_LOCK(?, 0)", Integer.class, ADVISORY_LOCK);
            if (acquired != null && acquired == 1) {
                running.set(true);
                advisoryLocked.set(true);
                return true;
            }
            return false;
        } catch (RuntimeException exception) {
            log.warn("Database reindex lease unavailable; falling back to the per-instance lock: {}",
                    exception.getMessage());
            return running.compareAndSet(false, true);
        }
    }

    private void releaseLease() {
        running.set(false);
        if (!advisoryLocked.getAndSet(false)) {
            return;
        }
        JdbcTemplate jdbc = jdbcProvider == null ? null : jdbcProvider.getIfAvailable();
        if (jdbc == null) {
            return;
        }
        try {
            jdbc.queryForObject("SELECT RELEASE_LOCK(?)", Integer.class, ADVISORY_LOCK);
        } catch (RuntimeException exception) {
            log.warn("Failed to release the reindex lease: {}", exception.getMessage());
        }
    }

    private long rebuild(SearchEntityType type, boolean dryRun) {
        try {
            String newIndex = type.physicalIndex(properties.getIndex().getPrefix(), nextVersion(type));
            deleteIfExists(newIndex);
            createIndex(type, newIndex);
            long indexed = type == SearchEntityType.CHURCH
                    ? indexChurches(newIndex)
                    : indexMembers(newIndex);
            long authoritative = type == SearchEntityType.CHURCH
                    ? churchRepository.countByDeletedFalse()
                    : memberRepository.count();
            if (indexed != authoritative) {
                throw new IllegalStateException("Reindex count mismatch for " + type
                        + ": indexed=" + indexed + " authoritative=" + authoritative);
            }
            if (!dryRun) {
                swapAliases(type, newIndex);
            }
            return indexed;
        } catch (IOException exception) {
            throw new IllegalStateException("Reindex failed for " + type, exception);
        }
    }

    private long indexChurches(String index) throws IOException {
        long count = 0;
        long lastId = 0L;
        while (true) {
            List<Church> churches = churchRepository.findByIdGreaterThanOrderByIdAsc(
                    lastId, PageRequest.of(0, BATCH_SIZE));
            if (churches.isEmpty()) {
                break;
            }
            StringBuilder bulk = new StringBuilder();
            for (Church church : churches) {
                long version = version(church.getUpdatedAt(), church.getCreatedAt());
                SearchDocument document = documentFactory.church(church, version);
                appendBulk(bulk, index, document);
            }
            executeBulk(bulk.toString());
            count += churches.size();
            lastId = churches.get(churches.size() - 1).getId();
            if (churches.size() < BATCH_SIZE) {
                break;
            }
        }
        return count;
    }

    private long indexMembers(String index) throws IOException {
        long count = 0;
        long lastId = 0L;
        while (true) {
            List<Member> members = memberRepository.findByIdGreaterThanOrderByIdAsc(
                    lastId, PageRequest.of(0, BATCH_SIZE));
            if (members.isEmpty()) {
                break;
            }
            Map<Long, List<String>> rolesByMember = roleFacetResolver.resolveAll(members);
            StringBuilder bulk = new StringBuilder();
            for (Member member : members) {
                long version = version(member.getUpdatedAt(), member.getCreatedAt());
                SearchDocument document = documentFactory.member(
                        member, version, rolesByMember.getOrDefault(member.getId(), List.of()));
                appendBulk(bulk, index, document);
            }
            executeBulk(bulk.toString());
            count += members.size();
            lastId = members.get(members.size() - 1).getId();
            if (members.size() < BATCH_SIZE) {
                break;
            }
        }
        return count;
    }

    private void appendBulk(StringBuilder bulk, String index, SearchDocument document) throws IOException {
        bulk.append("{\"index\":{\"_index\":\"").append(index)
                .append("\",\"_id\":\"").append(document.id())
                .append("\",\"version\":").append(document.documentVersion())
                .append(",\"version_type\":\"external_gte\"}}\n");
        bulk.append(objectMapper.writeValueAsString(document.fields())).append('\n');
    }

    private void executeBulk(String body) throws IOException {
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

    private void createIndex(SearchEntityType type, String index) throws IOException {
        String mapping = mappingFor(type);
        Request request = new Request("PUT", "/" + index);
        request.setJsonEntity(mapping);
        Response response = rest5Client.performRequest(request);
        if (response.getStatusCode() >= 300) {
            throw new IOException("Failed to create reindex target " + index);
        }
    }

    /**
     * Select a fresh physical index version so a repeat reindex can never delete the index
     * currently serving the read/write aliases. The previous index remains available for rollback.
     */
    private int nextVersion(SearchEntityType type) throws IOException {
        String pattern = properties.getIndex().getPrefix() + "-" + type.aliasSuffix() + "-v*";
        Request request = new Request("GET", "/_cat/indices/" + pattern + "?format=json&h=index");
        Response response = rest5Client.performRequest(request);
        if (response.getStatusCode() >= 300 || response.getEntity() == null) {
            return INITIAL_VERSION + 1;
        }
        JsonNode indices = objectMapper.readTree(response.getEntity().getContent());
        int highest = INITIAL_VERSION;
        java.util.regex.Pattern versionPattern = java.util.regex.Pattern.compile("-v(\\d+)$");
        for (JsonNode item : indices) {
            java.util.regex.Matcher matcher = versionPattern.matcher(item.path("index").asText(""));
            if (matcher.find()) {
                highest = Math.max(highest, Integer.parseInt(matcher.group(1)));
            }
        }
        return highest + 1;
    }

    private void deleteIfExists(String index) throws IOException {
        Response response = rest5Client.performRequest(new Request("HEAD", "/" + index));
        if (response.getStatusCode() == 200) {
            rest5Client.performRequest(new Request("DELETE", "/" + index));
        }
    }

    private void swapAliases(SearchEntityType type, String newIndex) throws IOException {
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

    private String mappingFor(SearchEntityType type) throws IOException {
        String resource = type == SearchEntityType.CHURCH
                ? "elasticsearch/mappings/churches-v1.json"
                : "elasticsearch/mappings/members-v1.json";
        try (InputStream input = new ClassPathResource(resource).getInputStream()) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private long version(LocalDateTime primary, LocalDateTime fallback) {
        LocalDateTime value = primary != null ? primary : fallback;
        return value == null ? System.currentTimeMillis() : value.toInstant(ZoneOffset.UTC).toEpochMilli();
    }
}
