package com.mikkytrionze.churchmanagement.search.application.service;

import co.elastic.clients.transport.rest5_client.low_level.Rest5Client;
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
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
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

    private final SearchProperties properties;
    private final ChurchRepository churchRepository;
    private final MemberRepository memberRepository;
    private final SearchDocumentFactory documentFactory;
    private final SearchRoleFacetResolver roleFacetResolver;
    private final SearchMetrics metrics;
    private final SearchIndexOutboxRepository outboxRepository;
    private final SearchIndexSupport indexSupport;
    private final ReindexLease lease;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public SearchReindexService(Rest5Client rest5Client,
                                SearchProperties properties,
                                ChurchRepository churchRepository,
                                MemberRepository memberRepository,
                                SearchDocumentFactory documentFactory,
                                SearchRoleFacetResolver roleFacetResolver,
                                SearchMetrics metrics,
                                SearchIndexOutboxRepository outboxRepository,
                                ObjectProvider<JdbcTemplate> jdbcProvider) {
        this.properties = properties;
        this.churchRepository = churchRepository;
        this.memberRepository = memberRepository;
        this.documentFactory = documentFactory;
        this.roleFacetResolver = roleFacetResolver;
        this.metrics = metrics;
        this.outboxRepository = outboxRepository;
        this.indexSupport = new SearchIndexSupport(rest5Client, properties);
        this.lease = new ReindexLease(jdbcProvider);
    }

    public SearchReindexResponse reindex(List<SearchEntityType> requestedTypes, boolean dryRun) {
        if (!lease.acquire(running)) {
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
            lease.release(running);
        }
    }

    public boolean isRunning() {
        return running.get();
    }

    private long rebuild(SearchEntityType type, boolean dryRun) {
        try {
            String newIndex = type.physicalIndex(properties.getIndex().getPrefix(), indexSupport.nextVersion(type));
            indexSupport.deleteIfExists(newIndex);
            indexSupport.createIndex(type, newIndex);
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
                indexSupport.swapAliases(type, newIndex);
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
                long version = indexSupport.version(church.getUpdatedAt(), church.getCreatedAt());
                SearchDocument document = documentFactory.church(church, version);
                indexSupport.appendBulk(bulk, index, document);
            }
            indexSupport.executeBulk(bulk.toString());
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
                long version = indexSupport.version(member.getUpdatedAt(), member.getCreatedAt());
                SearchDocument document = documentFactory.member(
                        member, version, rolesByMember.getOrDefault(member.getId(), List.of()));
                indexSupport.appendBulk(bulk, index, document);
            }
            indexSupport.executeBulk(bulk.toString());
            count += members.size();
            lastId = members.get(members.size() - 1).getId();
            if (members.size() < BATCH_SIZE) {
                break;
            }
        }
        return count;
    }
}
