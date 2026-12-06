package com.mikkytrionze.churchmanagement.search.infrastructure.elasticsearch;

import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * T051 - builds the church Elasticsearch query. Scope is a {@code terms} filter applied before
 * pagination; ranking is exact keyword, phrase prefix, analyzed match, then bounded fuzzy match.
 */
@Component
public class ChurchSearchQueryBuilder {

    public Map<String, Object> build(SearchQuery query, Collection<Long> scopedIds, boolean unrestricted) {
        Map<String, Object> bool = new LinkedHashMap<>();
        if (!unrestricted) {
            bool.put("filter", List.of(Map.of("terms", Map.of("id", new ArrayList<>(scopedIds)))));
        }
        bool.put("should", List.of(
                Map.of("term", Map.of("name.keyword", Map.of("value", query.normalizedQuery(), "boost", 10))),
                Map.of("match_phrase_prefix", Map.of("name", Map.of("query", query.normalizedQuery(), "boost", 5))),
                Map.of("match", Map.of("name", Map.of(
                        "query", query.normalizedQuery(), "operator", "and", "boost", 3))),
                Map.of("multi_match", Map.of(
                        "query", query.normalizedQuery(),
                        "fields", List.of("name", "address", "parentChurchName"),
                        // Require every token: OR semantics let a multi-word negative
                        // query match on one incidental fuzzy token ("no" ~ "…"),
                        // producing results for a query the user expected zero for.
                        "operator", "and",
                        "fuzziness", "AUTO",
                        "prefix_length", 1,
                        "max_expansions", ElasticsearchQueryConstants.MAX_EXPANSIONS,
                        "boost", 1))));
        bool.put("minimum_should_match", 1);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", Map.of("bool", bool));
        body.put("sort", List.of(
                Map.of("_score", Map.of("order", "desc")),
                Map.of("name.keyword", Map.of("order", "asc")),
                Map.of("id", Map.of("order", "asc"))));
        body.put("size", query.limit());
        body.put("from", query.page() * query.limit());
        body.put("track_total_hits", true);
        return body;
    }
}
