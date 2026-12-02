package com.mikkytrionze.churchmanagement.search.infrastructure.fallback;

import com.mikkytrionze.churchmanagement.search.domain.SearchGateway;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchBackendException;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchDocument;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchGroup;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import com.mikkytrionze.churchmanagement.search.infrastructure.elasticsearch.ElasticsearchSearchGateway;
import com.mikkytrionze.churchmanagement.search.infrastructure.observability.SearchMetrics;
import java.util.Collection;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * T057 - routes reads to Elasticsearch while the breaker is closed and to the scoped MySQL
 * fallback while open or on failure. Writes always target Elasticsearch; the outbox retries them.
 *
 * <p>Client errors (4xx) do not open the circuit breaker: an invalid or out-of-window request is
 * not evidence that Elasticsearch is unavailable. The last-backend marker is request-scoped so
 * concurrent searches cannot report each other's backend.</p>
 */
@Primary
@Component
@RequiredArgsConstructor
public class SearchGatewayRouter implements SearchGateway {

    private final ElasticsearchSearchGateway elasticsearchGateway;
    private final MySqlSearchGateway mySqlGateway;
    private final SearchCircuitBreaker circuitBreaker;
    private final SearchMetrics metrics;
    private final ThreadLocal<String> lastBackend = ThreadLocal.withInitial(() -> "ELASTICSEARCH");

    @Override
    public SearchGroup searchType(SearchQuery query,
                                  SearchEntityType type,
                                  Collection<Long> scopedIds,
                                  boolean unrestricted) {
        if (circuitBreaker.allowRequest()) {
            try {
                SearchGroup group = elasticsearchGateway.searchType(query, type, scopedIds, unrestricted);
                circuitBreaker.recordSuccess();
                lastBackend.set("ELASTICSEARCH");
                return group;
            } catch (SearchBackendException exception) {
                metrics.recordQueryFallback();
                if (!exception.isClientError()) {
                    circuitBreaker.recordFailure();
                }
            } catch (RuntimeException exception) {
                circuitBreaker.recordFailure();
                metrics.recordQueryFallback();
            }
        } else {
            metrics.recordQueryFallback();
        }
        lastBackend.set("MYSQL_FALLBACK");
        return mySqlGateway.searchType(query, type, scopedIds, unrestricted);
    }

    @Override
    public void upsert(SearchDocument document) {
        elasticsearchGateway.upsert(document);
    }

    @Override
    public void delete(SearchEntityType type, long id, long documentVersion) {
        elasticsearchGateway.delete(type, id, documentVersion);
    }

    @Override
    public boolean isAvailable() {
        return elasticsearchGateway.isAvailable();
    }

    public String lastBackend() {
        return lastBackend.get();
    }
}
