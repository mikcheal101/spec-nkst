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

    public static final int MAX_CODE_POINTS = 200;
    public static final int MIN_LIMIT = 1;
    public static final int MAX_LIMIT = 50;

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
        if (page < 0) {
            throw new SearchException(SearchErrorCode.INVALID_LIMIT, "page must be 0 or greater");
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
