package com.mikkytrionze.churchmanagement.search.application.service;

import com.mikkytrionze.churchmanagement.search.application.SearchPermissionResolver;
import com.mikkytrionze.churchmanagement.search.application.SearchQueryNormalizer;
import com.mikkytrionze.churchmanagement.search.application.SearchResponseAssembler;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchErrorCode;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchException;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchGroup;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import com.mikkytrionze.churchmanagement.search.infrastructure.fallback.SearchGatewayRouter;
import com.mikkytrionze.churchmanagement.search.infrastructure.observability.SearchMetrics;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** T058 - validates, scopes, executes, and assembles a permission-scoped search request. */
@Slf4j
@Service
@RequiredArgsConstructor
public class SearchQueryService {

    private final SearchQueryNormalizer normalizer;
    private final SearchPermissionResolver permissionResolver;
    private final SearchGatewayRouter gateway;
    private final SearchResponseAssembler assembler;
    private final SearchMetrics metrics;

    public SearchServiceResult search(String q,
                                      List<String> types,
                                      int limit,
                                      int page,
                                      boolean includeEmpty) {
        long started = System.nanoTime();
        SearchQuery query = normalizer.normalize(q, types, limit, page, includeEmpty);
        SearchPermissionResolver.SearchScope scope = permissionResolver.resolve(query.types());
        Collected collected = collectGroups(query, scope);
        if (collected.completedTypes() == 0) {
            throw new SearchException(SearchErrorCode.SEARCH_UNAVAILABLE);
        }
        List<SearchGroup> assembled = assembler.assemble(query, collected.groups());
        if (includeEmpty) {
            assembled = withEmptyGroups(query, scope, assembled);
        }
        long tookMs = Duration.ofNanos(System.nanoTime() - started).toMillis();
        metrics.recordQueryDuration(Duration.ofMillis(tookMs));
        // A failed type means at least one group could not be served by Elasticsearch,
        // so report the degraded/fallback backend even if the remaining types succeeded.
        boolean fallbackBackend = collected.degraded() || collected.fallbackUsed();
        return new SearchServiceResult(query, fallbackBackend ? "MYSQL_FALLBACK" : "ELASTICSEARCH",
                fallbackBackend, tookMs, assembled);
    }

    private Collected collectGroups(SearchQuery query, SearchPermissionResolver.SearchScope scope) {
        List<SearchGroup> groups = new ArrayList<>();
        boolean degraded = false;
        boolean fallbackUsed = false;
        int completedTypes = 0;
        if (!scope.unrestricted() && scope.scopedChurchIds().isEmpty()) {
            // Fail closed: a non-super-admin with no scope sees nothing.
            for (SearchEntityType type : scope.types()) {
                groups.add(new SearchGroup(type, label(type), 0, false, List.of()));
            }
            completedTypes = groups.size();
        } else {
            for (SearchEntityType type : scope.types()) {
                try {
                    groups.add(gateway.searchType(query, type, scope.scopedChurchIds(), scope.unrestricted()));
                    completedTypes++;
                    if ("MYSQL_FALLBACK".equals(gateway.lastBackend())) {
                        fallbackUsed = true;
                    }
                } catch (RuntimeException exception) {
                    degraded = true;
                    log.warn("Search type {} failed; continuing with the remaining types", type, exception);
                }
            }
        }
        return new Collected(groups, degraded, fallbackUsed, completedTypes);
    }

    private record Collected(List<SearchGroup> groups, boolean degraded, boolean fallbackUsed, int completedTypes) {
    }

    private List<SearchGroup> withEmptyGroups(SearchQuery query,
                                               SearchPermissionResolver.SearchScope scope,
                                               List<SearchGroup> groups) {
        List<SearchGroup> result = new ArrayList<>(groups);
        for (SearchEntityType type : scope.types()) {
            boolean present = groups.stream().anyMatch(group -> group.type() == type);
            if (!present) {
                result.add(new SearchGroup(type, label(type), 0, false, List.of()));
            }
        }
        return result;
    }

    private String label(SearchEntityType type) {
        return type == SearchEntityType.CHURCH ? "Churches" : "People";
    }
}
