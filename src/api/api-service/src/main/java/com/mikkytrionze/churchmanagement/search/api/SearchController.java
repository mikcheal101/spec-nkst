package com.mikkytrionze.churchmanagement.search.api;

import com.mikkytrionze.churchmanagement.search.api.response.SearchResponse;
import com.mikkytrionze.churchmanagement.search.application.service.SearchQueryService;
import com.mikkytrionze.churchmanagement.search.application.service.SearchServiceResult;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** T060 - permission-scoped global search endpoint. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/search")
public class SearchController {

    private final SearchQueryService searchQueryService;

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<SearchResponse> search(
            @RequestParam("q") String q,
            @RequestParam(value = "types", required = false) List<String> types,
            @RequestParam(value = "limit", defaultValue = SearchApiDefaults.DEFAULT_LIMIT) int limit,
            @RequestParam(value = "page", defaultValue = SearchApiDefaults.DEFAULT_PAGE) int page,
            @RequestParam(value = "includeEmpty", defaultValue = SearchApiDefaults.DEFAULT_INCLUDE_EMPTY) boolean includeEmpty) {
        SearchServiceResult result = searchQueryService.search(q, types, limit, page, includeEmpty);
        return ResponseEntity.ok(toResponse(result));
    }

    private SearchResponse toResponse(SearchServiceResult result) {
        List<com.mikkytrionze.churchmanagement.search.api.response.SearchGroup> groups = result.groups().stream()
                .map(group -> new com.mikkytrionze.churchmanagement.search.api.response.SearchGroup(
                        group.type().name(),
                        group.label(),
                        group.total(),
                        group.hasMore(),
                        group.results().stream()
                                .map(item -> new com.mikkytrionze.churchmanagement.search.api.response.SearchResult(
                                        item.type().name(),
                                        item.id(),
                                        item.title(),
                                        item.subtitle(),
                                        item.context(),
                                        item.targetPath(),
                                        item.facets()))
                                .toList()))
                .toList();
        return new SearchResponse(
                result.query().trimmedQuery(),
                result.query().normalizedQuery(),
                result.backend(),
                result.degraded(),
                result.tookMs(),
                groups);
    }
}
