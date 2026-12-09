package com.mikkytrionze.churchmanagement.search.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import co.elastic.clients.transport.rest5_client.low_level.Request;
import co.elastic.clients.transport.rest5_client.low_level.Response;
import co.elastic.clients.transport.rest5_client.low_level.Rest5Client;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.search.application.SearchDocumentFactory;
import com.mikkytrionze.churchmanagement.search.application.SearchRoleFacetResolver;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchErrorCode;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchException;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchIndexEventType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchOutboxStatus;
import com.mikkytrionze.churchmanagement.search.infrastructure.config.SearchProperties;
import com.mikkytrionze.churchmanagement.search.infrastructure.fallback.SearchGatewayRouter;
import com.mikkytrionze.churchmanagement.search.infrastructure.observability.SearchMetrics;
import com.mikkytrionze.churchmanagement.search.infrastructure.persistence.SearchIndexOutboxEvent;
import com.mikkytrionze.churchmanagement.search.infrastructure.persistence.SearchIndexOutboxRepository;
import java.time.Instant;
import java.util.List;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * T081 round-5: pins the reachable search misses — the {@code claimed == null}
 * skip in {@code SearchOutboxDispatcher} (line 121), the {@code GET_LOCK}
 * null-result rejection in {@code SearchReindexService} (line 125), and a
 * consecutive-run pin proving the lease release resets the instance lock
 * (line 143). The double-checked-locking inner miss (dispatcher line 46),
 * the null-provider guard (reindex line 119) and the empty-bulk guard (lines
 * 239/240) are single-threaded-unreachable races/defensive guards documented
 * as dead in the round report instead of forced.
 */
class CovPushProfSearchRound5SearchTest {

    private SearchOutboxDispatcher dispatcher(
            SearchIndexOutboxRepository repository,
            PlatformTransactionManager transactionManager) {
        SearchProperties properties = new SearchProperties();
        properties.getOutbox().setMaxAttempts(8);
        properties.getOutbox().setBatchSize(10);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        return new SearchOutboxDispatcher(repository,
                mock(SearchDocumentFactory.class), mock(SearchGatewayRouter.class), properties,
                new SearchOutboxLease(), mock(SearchMetrics.class),
                mock(ChurchRepository.class), mock(MemberRepository.class), transactionManager);
    }

    @Test
    void nullClaimIsSkippedWithoutHydration() {
        SearchIndexOutboxRepository repository = mock(SearchIndexOutboxRepository.class);
        SearchOutboxDispatcher target = dispatcher(repository, mock(PlatformTransactionManager.class));
        SearchIndexOutboxEvent row = SearchIndexOutboxEvent.builder()
                .id(1L).eventId("e").schemaVersion(1)
                .eventType(SearchIndexEventType.UPSERT).entityType(SearchEntityType.CHURCH)
                .entityId(42L).documentVersion(100L).status(SearchOutboxStatus.PENDING)
                .attempts(0).createdAt(Instant.now()).build();
        when(repository.findNextEligible(any(), eq(10))).thenReturn(List.of(row));

        target.dispatchPending();

        verify(repository, never()).findById(1L);
        verify(repository, never()).finalizeSent(eq(1L), any());
    }

    private Response response(int status, String body) {
        Response response = mock(Response.class);
        when(response.getStatusCode()).thenReturn(status);
        if (body != null) {
            when(response.getEntity()).thenReturn(new StringEntity(body));
        }
        return response;
    }

    private SearchReindexService reindexService(Rest5Client client,
            ObjectProvider<JdbcTemplate> jdbcProvider,
            ChurchRepository churchRepository,
            MemberRepository memberRepository,
            SearchIndexOutboxRepository outboxRepository) {
        SearchProperties properties = new SearchProperties();
        properties.getIndex().setPrefix("test");
        return new SearchReindexService(client, properties, churchRepository, memberRepository,
                new SearchDocumentFactory(), mock(SearchRoleFacetResolver.class),
                mock(SearchMetrics.class), outboxRepository, jdbcProvider);
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void nullAdvisoryResultRejectsRun() {
        Rest5Client client = mock(Rest5Client.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ObjectProvider<JdbcTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(jdbc);
        when(jdbc.queryForObject(contains("GET_LOCK"), eq(Integer.class), any()))
                .thenReturn(null);
        SearchReindexService service = reindexService(client, provider,
                mock(ChurchRepository.class), mock(MemberRepository.class),
                mock(SearchIndexOutboxRepository.class));

        SearchException ex = assertThrows(SearchException.class,
                () -> service.reindex(List.of(SearchEntityType.CHURCH), true));

        assertEquals(SearchErrorCode.REINDEX_IN_PROGRESS, ex.getCode());
        assertFalse(service.isRunning());
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void consecutiveDryRunsProveLeaseRelease() throws Exception {
        Rest5Client client = mock(Rest5Client.class);
        when(client.performRequest(any(Request.class))).thenAnswer(invocation ->
                "HEAD".equals(((Request) invocation.getArgument(0)).getMethod())
                        ? response(404, null) : response(200, null));
        ChurchRepository churches = mock(ChurchRepository.class);
        MemberRepository members = mock(MemberRepository.class);
        when(churches.findByIdGreaterThanOrderByIdAsc(anyLong(), any(PageRequest.class)))
                .thenReturn(List.of());
        when(members.findByIdGreaterThanOrderByIdAsc(anyLong(), any(PageRequest.class)))
                .thenReturn(List.of());
        when(churches.countByDeletedFalse()).thenReturn(0L);
        when(members.count()).thenReturn(0L);
        ObjectProvider<JdbcTemplate> provider = mock(ObjectProvider.class);
        SearchReindexService service = reindexService(client, provider, churches, members,
                mock(SearchIndexOutboxRepository.class));

        assertTrue(service.reindex(List.of(), true).completed());
        assertFalse(service.isRunning());
        assertTrue(service.reindex(List.of(), true).completed());
        assertFalse(service.isRunning());
        verify(members, org.mockito.Mockito.times(2)).count();
    }
}
