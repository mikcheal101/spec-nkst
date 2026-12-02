package com.mikkytrionze.churchmanagement.search.infrastructure.fallback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchGroup;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import com.mikkytrionze.churchmanagement.search.infrastructure.elasticsearch.ElasticsearchSearchGateway;
import com.mikkytrionze.churchmanagement.search.infrastructure.observability.SearchMetrics;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** T041 - breaker/router fallback semantics. */
@ExtendWith(MockitoExtension.class)
class SearchFallbackIntegrationTest {

    @Mock private ElasticsearchSearchGateway elasticsearchGateway;
    @Mock private MySqlSearchGateway mySqlGateway;
    @Mock private SearchMetrics metrics;

    private SearchCircuitBreaker breaker;
    private SearchGatewayRouter router;
    private SearchQuery query;
    private SearchGroup mysqlGroup;

    @BeforeEach
    void setUp() {
        breaker = new SearchCircuitBreaker(1000);
        router = new SearchGatewayRouter(elasticsearchGateway, mySqlGateway, breaker, metrics);
        query = new SearchQuery("grace", "grace", "grace", Set.of(SearchEntityType.CHURCH), 5, 0, false);
        mysqlGroup = new SearchGroup(SearchEntityType.CHURCH, "Churches", 0, false, List.of());
    }

    @Test
    void elasticsearchFailureFallsBackToScopedMySql() {
        when(elasticsearchGateway.searchType(any(), any(), any(), anyBoolean()))
                .thenThrow(new IllegalStateException("down"));
        when(mySqlGateway.searchType(any(), any(), any(), anyBoolean())).thenReturn(mysqlGroup);

        SearchGroup result = router.searchType(query, SearchEntityType.CHURCH, Set.of(1L), false);

        assertThat(result).isSameAs(mysqlGroup);
        assertThat(router.lastBackend()).isEqualTo("MYSQL_FALLBACK");
        assertThat(breaker.state()).isEqualTo(SearchCircuitBreaker.State.OPEN);
        verify(metrics).recordQueryFallback();
    }

    @Test
    void openBreakerSkipsElasticsearchEntirely() {
        breaker.recordFailure();
        when(mySqlGateway.searchType(any(), any(), any(), anyBoolean())).thenReturn(mysqlGroup);

        router.searchType(query, SearchEntityType.CHURCH, Set.of(1L), false);

        verify(elasticsearchGateway, never()).searchType(any(), any(), any(), anyBoolean());
        assertThat(router.lastBackend()).isEqualTo("MYSQL_FALLBACK");
    }

    @Test
    void successUsesElasticsearchAndClosesTheBreaker() {
        SearchGroup esGroup = new SearchGroup(SearchEntityType.CHURCH, "Churches", 1, false, List.of());
        when(elasticsearchGateway.searchType(any(), any(), any(), anyBoolean())).thenReturn(esGroup);

        SearchGroup result = router.searchType(query, SearchEntityType.CHURCH, Set.of(), true);

        assertThat(result).isSameAs(esGroup);
        assertThat(router.lastBackend()).isEqualTo("ELASTICSEARCH");
        assertThat(breaker.state()).isEqualTo(SearchCircuitBreaker.State.CLOSED);
        verify(mySqlGateway, never()).searchType(any(), any(), any(), anyBoolean());
    }
}
