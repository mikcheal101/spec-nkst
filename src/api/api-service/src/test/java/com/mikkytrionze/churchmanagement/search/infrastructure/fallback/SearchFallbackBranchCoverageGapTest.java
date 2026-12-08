package com.mikkytrionze.churchmanagement.search.infrastructure.fallback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchGroup;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchResult;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * T199 - closes the residual fallback branches: the has-more boundary on both the church
 * and member fallback paths, and the still-open circuit-breaker window.
 */
@ExtendWith(MockitoExtension.class)
class SearchFallbackBranchCoverageGapTest {

    @Mock private ChurchMySqlSearchQuery churchQuery;
    @Mock private MemberMySqlSearchQuery memberQuery;

    private MySqlSearchGateway gateway;

    @BeforeEach
    void setUp() {
        gateway = new MySqlSearchGateway(churchQuery, memberQuery);
    }

    private static SearchQuery query() {
        return new SearchQuery("grace", "grace", "grace", Set.of(), 10, 0, false);
    }

    private static SearchResult result(SearchEntityType type, long id) {
        return new SearchResult(type, id, "Grace", null, null, "/" + id, List.of());
    }

    @Test
    void churchHasMoreWhenTotalExceedsFirstPageAndMemberDoesNot() {
        SearchQuery query = query();
        when(churchQuery.search(any(SearchQuery.class), any(), anyBoolean()))
                .thenReturn(new PageImpl<Church>(List.of(), PageRequest.of(0, 10), 25));
        when(churchQuery.results(any())).thenReturn(List.of(result(SearchEntityType.CHURCH, 1L)));
        when(memberQuery.search(any(SearchQuery.class), any(), anyBoolean()))
                .thenReturn(new PageImpl<Member>(List.of(), PageRequest.of(0, 10), 5));
        when(memberQuery.results(any())).thenReturn(List.of(result(SearchEntityType.MEMBER, 2L)));

        SearchGroup churches = gateway.searchType(query, SearchEntityType.CHURCH, Set.of(1L), false);
        SearchGroup members = gateway.searchType(query, SearchEntityType.MEMBER, Set.of(1L), false);

        assertThat(churches.hasMore()).isTrue();
        assertThat(churches.total()).isEqualTo(25);
        assertThat(churches.results()).hasSize(1);
        assertThat(members.hasMore()).isFalse();
        assertThat(members.total()).isEqualTo(5);
        assertThat(members.results()).hasSize(1);
    }

    @Test
    void exactPageBoundaryHasNoMoreAndOverflowMemberPageHasMore() {
        SearchQuery query = query();
        when(churchQuery.search(any(SearchQuery.class), any(), anyBoolean()))
                .thenReturn(new PageImpl<Church>(List.of(), PageRequest.of(0, 10), 10));
        when(churchQuery.results(any())).thenReturn(List.of());
        when(memberQuery.search(any(SearchQuery.class), any(), anyBoolean()))
                .thenReturn(new PageImpl<Member>(List.of(), PageRequest.of(0, 10), 11));
        when(memberQuery.results(any())).thenReturn(List.of(result(SearchEntityType.MEMBER, 9L)));

        SearchGroup churches = gateway.searchType(query, SearchEntityType.CHURCH, Set.of(1L), true);
        SearchGroup members = gateway.searchType(query, SearchEntityType.MEMBER, Set.of(1L), true);

        assertThat(churches.hasMore()).isFalse();
        assertThat(members.hasMore()).isTrue();
    }

    @Test
    void openBreakerDeniesWhileTheWindowIsStillOpen() {
        SearchCircuitBreaker breaker = new SearchCircuitBreaker(60_000L);
        breaker.recordFailure();

        assertThat(breaker.allowRequest()).isFalse();
        assertThat(breaker.state()).isEqualTo(SearchCircuitBreaker.State.OPEN);
    }

    @Test
    void openBreakerAdmitsAProbeOnceTheWindowExpires() {
        SearchCircuitBreaker breaker = new SearchCircuitBreaker(0L);
        breaker.recordFailure();

        assertThat(breaker.allowRequest()).isTrue();
        assertThat(breaker.state()).isEqualTo(SearchCircuitBreaker.State.HALF_OPEN);
    }
}
