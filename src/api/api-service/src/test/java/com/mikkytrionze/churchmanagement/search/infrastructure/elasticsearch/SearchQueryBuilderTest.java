package com.mikkytrionze.churchmanagement.search.infrastructure.elasticsearch;

import static org.assertj.core.api.Assertions.assertThat;

import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** T051/T052 - scoped query bodies for church and member search. */
class SearchQueryBuilderTest {

    private final ChurchSearchQueryBuilder churches = new ChurchSearchQueryBuilder();
    private final MemberSearchQueryBuilder members = new MemberSearchQueryBuilder();

    private SearchQuery query(int limit, int page) {
        return new SearchQuery("Grace", "Grace", "grace", Set.of(SearchEntityType.CHURCH,
                SearchEntityType.MEMBER), limit, page, false);
    }

    @Test
    @SuppressWarnings("unchecked")
    void scopedChurchQueryAppliesTermsFilterBeforePagination() {
        Map<String, Object> body = churches.build(query(5, 2), List.of(1L, 2L), false);

        Map<String, Object> bool = (Map<String, Object>) ((Map<String, Object>) body.get("query")).get("bool");
        assertThat((List<Map<String, Object>>) bool.get("filter"))
                .containsExactly(Map.of("terms", Map.of("id", List.of(1L, 2L))));
        assertThat(body).containsEntry("size", 5).containsEntry("from", 10);
        assertThat(body.get("sort").toString()).contains("_score", "name.keyword", "id");
    }

    @Test
    @SuppressWarnings("unchecked")
    void unrestrictedChurchQueryHasNoScopeFilter() {
        Map<String, Object> body = churches.build(query(5, 0), List.of(9L), true);
        Map<String, Object> bool = (Map<String, Object>) ((Map<String, Object>) body.get("query")).get("bool");

        assertThat(bool).doesNotContainKey("filter");
        assertThat(bool).containsKey("should");
        assertThat(bool).containsEntry("minimum_should_match", 1);
        // Multi-word negatives must not match one incidental fuzzy token.
        assertThat(body.toString()).contains("operator=and");
    }

    @Test
    @SuppressWarnings("unchecked")
    void scopedMemberQueryFiltersByChurchId() {
        Map<String, Object> body = members.build(query(50, 1), Set.of(3L, 4L), false);
        Map<String, Object> bool = (Map<String, Object>) ((Map<String, Object>) body.get("query")).get("bool");

        List<Map<String, Object>> filters = (List<Map<String, Object>>) bool.get("filter");
        assertThat(filters).hasSize(1);
        Map<String, Object> terms = (Map<String, Object>) filters.get(0).get("terms");
        assertThat((List<Long>) terms.get("churchId")).containsExactlyInAnyOrder(3L, 4L);
        assertThat(body).containsEntry("size", 50).containsEntry("from", 50);
        assertThat(body.get("sort").toString()).contains("fullName.keyword", "id");
    }

    @Test
    void memberQueryIncludesPhoneAndEmailExactMatches() {
        Map<String, Object> body = members.build(query(5, 0), Set.of(), true);

        assertThat(body.toString()).contains("tel", "emailAddress", "fuzziness", "AUTO", "operator=and");
    }
}
