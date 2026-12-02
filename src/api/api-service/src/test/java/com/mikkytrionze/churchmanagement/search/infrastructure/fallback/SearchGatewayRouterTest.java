package com.mikkytrionze.churchmanagement.search.infrastructure.fallback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.search.domain.model.SearchDocument;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchGroup;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import com.mikkytrionze.churchmanagement.search.infrastructure.elasticsearch.ElasticsearchSearchGateway;
import com.mikkytrionze.churchmanagement.search.infrastructure.observability.SearchMetrics;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** T057 - breaker-aware routing between Elasticsearch and the scoped fallback. */
@ExtendWith(MockitoExtension.class)
class SearchGatewayRouterTest {

    @Mock private ElasticsearchSearchGateway elasticsearchGateway;
    @Mock private MySqlSearchGateway mySqlGateway;
    @Mock private SearchCircuitBreaker circuitBreaker;
    @Mock private SearchMetrics metrics;

    @InjectMocks private SearchGatewayRouter router;

    private final SearchQuery query = new SearchQuery("grace", "grace", "grace",
            Set.of(SearchEntityType.CHURCH), 5, 0, false);

    private SearchGroup group(String label) {
        return new SearchGroup(SearchEntityType.CHURCH, label, 0, false, List.of());
    }

    @Test
    void closedBreakerUsesElasticsearch() {
        when(circuitBreaker.allowRequest()).thenReturn(true);
        when(elasticsearchGateway.searchType(any(), any(), any(), anyBoolean())).thenReturn(group("Churches"));

        SearchGroup result = router.searchType(query, SearchEntityType.CHURCH, Set.of(1L), false);

        assertThat(result.label()).isEqualTo("Churches");
        assertThat(router.lastBackend()).isEqualTo("ELASTICSEARCH");
        verify(circuitBreaker).recordSuccess();
    }

    @Test
    void elasticsearchFailureOpensTheBreakerAndFallsBack() {
        when(circuitBreaker.allowRequest()).thenReturn(true);
        when(elasticsearchGateway.searchType(any(), any(), any(), anyBoolean()))
                .thenThrow(new IllegalStateException("es down"));
        when(mySqlGateway.searchType(any(), any(), any(), anyBoolean())).thenReturn(group("Fallback"));

        SearchGroup result = router.searchType(query, SearchEntityType.CHURCH, Set.of(1L), false);

        assertThat(result.label()).isEqualTo("Fallback");
        assertThat(router.lastBackend()).isEqualTo("MYSQL_FALLBACK");
        verify(circuitBreaker).recordFailure();
        verify(metrics).recordQueryFallback();
    }

    @Test
    void clientErrorFallsBackWithoutOpeningTheBreaker() {
        when(circuitBreaker.allowRequest()).thenReturn(true);
        when(elasticsearchGateway.searchType(any(), any(), any(), anyBoolean()))
                .thenThrow(new com.mikkytrionze.churchmanagement.search.domain.exception.SearchBackendException(
                        com.mikkytrionze.churchmanagement.search.domain.exception.SearchBackendException.Kind.CLIENT_ERROR,
                        400, "bad request"));
        when(mySqlGateway.searchType(any(), any(), any(), anyBoolean())).thenReturn(group("Fallback"));

        SearchGroup result = router.searchType(query, SearchEntityType.CHURCH, Set.of(1L), false);

        assertThat(result.label()).isEqualTo("Fallback");
        verify(circuitBreaker, org.mockito.Mockito.never()).recordFailure();
        verify(metrics).recordQueryFallback();
    }

    @Test
    void serverErrorFallsBackAndOpensTheBreaker() {
        when(circuitBreaker.allowRequest()).thenReturn(true);
        when(elasticsearchGateway.searchType(any(), any(), any(), anyBoolean()))
                .thenThrow(new com.mikkytrionze.churchmanagement.search.domain.exception.SearchBackendException(
                        com.mikkytrionze.churchmanagement.search.domain.exception.SearchBackendException.Kind.SERVER_ERROR,
                        503, "unavailable"));
        when(mySqlGateway.searchType(any(), any(), any(), anyBoolean())).thenReturn(group("Fallback"));

        SearchGroup result = router.searchType(query, SearchEntityType.CHURCH, Set.of(1L), false);

        assertThat(result.label()).isEqualTo("Fallback");
        verify(circuitBreaker).recordFailure();
        verify(metrics).recordQueryFallback();
    }

    @Test
    void aFreshRouterDefaultsToTheElasticsearchBackendLabel() {
        assertThat(router.lastBackend()).isEqualTo("ELASTICSEARCH");
    }

    @Test
    void openBreakerSkipsElasticsearchEntirely() {
        when(circuitBreaker.allowRequest()).thenReturn(false);
        when(mySqlGateway.searchType(any(), any(), any(), anyBoolean())).thenReturn(group("Fallback"));

        SearchGroup result = router.searchType(query, SearchEntityType.CHURCH, Set.of(1L), false);

        assertThat(result.label()).isEqualTo("Fallback");
        verify(elasticsearchGateway, org.mockito.Mockito.never()).searchType(any(), any(), any(), anyBoolean());
        verify(metrics).recordQueryFallback();
    }

    @Test
    void writesAndAvailabilityDelegateToElasticsearch() {
        SearchDocument document = new SearchDocument(SearchEntityType.CHURCH, 1L, Map.of("name", "G"), 1L);
        when(elasticsearchGateway.isAvailable()).thenReturn(true);

        router.upsert(document);
        router.delete(SearchEntityType.CHURCH, 1L, 2L);

        verify(elasticsearchGateway).upsert(document);
        verify(elasticsearchGateway).delete(SearchEntityType.CHURCH, 1L, 2L);
        assertThat(router.isAvailable()).isTrue();
    }
}
