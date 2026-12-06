package com.mikkytrionze.churchmanagement.search.application;

import com.mikkytrionze.churchmanagement.search.domain.exception.SearchErrorCode;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchException;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

/** T047 - validates and normalizes a search request (data-model.md §3.1). */
@Component
public class SearchQueryNormalizer {

    /**
     * Global search bound. Intentionally larger than the church-path cap in
     * {@code ChurchController} (HYG-US3-MAG-004): global search fans out across member and
     * church indexes and truncates before the query builders run. The two caps are not
     * unified; each endpoint documents its own rejection.
     */
    public static final int MAX_CODE_POINTS = 200;
    public static final int MIN_LIMIT = 1;
    public static final int MAX_LIMIT = 50;
    /** Elasticsearch's default {@code index.max_result_window}. */
    public static final int MAX_RESULT_WINDOW = 10_000;
    public static final int MAX_PAGE = MAX_RESULT_WINDOW;

    public SearchQuery normalize(String q, List<String> requestedTypes, int limit, int page, boolean includeEmpty) {
        if (q == null || q.trim().isEmpty()) {
            throw new SearchException(SearchErrorCode.INVALID_QUERY);
        }
        String trimmed = q.trim();
        if (trimmed.codePointCount(0, trimmed.length()) > MAX_CODE_POINTS) {
            throw new SearchException(SearchErrorCode.QUERY_TOO_LONG);
        }
        if (limit < MIN_LIMIT || limit > MAX_LIMIT) {
            throw new SearchException(SearchErrorCode.INVALID_LIMIT);
        }
        if (page < 0 || page > MAX_PAGE) {
            throw new SearchException(SearchErrorCode.INVALID_LIMIT, "page must be between 0 and " + MAX_PAGE);
        }
        if ((long) (page + 1) * limit > MAX_RESULT_WINDOW) {
            throw new SearchException(SearchErrorCode.INVALID_LIMIT,
                    "page * limit must not exceed " + MAX_RESULT_WINDOW);
        }
        String collapsed = trimmed.replaceAll("\\s+", " ");
        String normalized = Normalizer.normalize(collapsed, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        return new SearchQuery(trimmed, trimmed, normalized, parseTypes(requestedTypes), limit, page, includeEmpty);
    }

    private Set<SearchEntityType> parseTypes(List<String> requestedTypes) {
        if (requestedTypes == null || requestedTypes.isEmpty()) {
            return Set.of(SearchEntityType.values());
        }
        Set<SearchEntityType> parsed = new LinkedHashSet<>();
        for (String raw : requestedTypes) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            for (String value : raw.split(",")) {
                String candidate = value.trim().toUpperCase(Locale.ROOT);
                if (candidate.isEmpty()) {
                    continue;
                }
                try {
                    parsed.add(SearchEntityType.valueOf(candidate));
                } catch (IllegalArgumentException exception) {
                    throw new SearchException(SearchErrorCode.INVALID_RESULT_TYPE, "Unknown search result type: " + value);
                }
            }
        }
        if (parsed.isEmpty()) {
            throw new SearchException(SearchErrorCode.INVALID_RESULT_TYPE);
        }
        return Set.copyOf(parsed);
    }
}
