package com.mikkytrionze.churchmanagement.search.application;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxDispatcher;
import com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxLease;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchDocument;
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
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/** T042 - outbox state machine, backoff, and stale-version handling. */
@ExtendWith(MockitoExtension.class)
class SearchOutboxDispatcherTest {

    @Mock private SearchIndexOutboxRepository repository;
    @Mock private SearchDocumentFactory documentFactory;
    @Mock private SearchGatewayRouter gateway;
    @Mock private SearchMetrics metrics;
    @Mock private ChurchRepository churchRepository;
    @Mock private MemberRepository memberRepository;
    @Mock private PlatformTransactionManager transactionManager;

    private SearchOutboxDispatcher dispatcher;
    private SearchProperties properties;

    @BeforeEach
    void setUp() {
        properties = new SearchProperties();
        properties.getOutbox().setMaxAttempts(8);
        properties.getOutbox().setBatchSize(10);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        dispatcher = new SearchOutboxDispatcher(repository, documentFactory, gateway, properties,
                new SearchOutboxLease(), metrics, churchRepository, memberRepository, transactionManager);
    }

    private SearchIndexOutboxEvent row(int attempts) {
        return SearchIndexOutboxEvent.builder()
                .id(1L).eventId("e").schemaVersion(1)
                .eventType(SearchIndexEventType.UPSERT).entityType(SearchEntityType.CHURCH)
                .entityId(42L).documentVersion(100L).status(SearchOutboxStatus.IN_PROGRESS)
                .attempts(attempts).createdAt(Instant.now()).build();
    }

    @Test
    void successfulDispatchFinalizesAsSent() {
        SearchIndexOutboxEvent row = row(0);
        Church church = Church.builder().id(42L).name("GRACE").address("A").status("ACTIVE").build();
        when(repository.findNextEligible(any(), eq(10))).thenReturn(List.of(row));
        when(repository.claim(eq(1L), anyString(), any())).thenReturn(1);
        when(repository.findById(1L)).thenReturn(Optional.of(row));
        when(churchRepository.findWithParentById(42L)).thenReturn(Optional.of(church));
        when(documentFactory.church(eq(church), anyLong())).thenReturn(
                new SearchDocument(SearchEntityType.CHURCH, 42L, java.util.Map.of("name", "GRACE"), 100L));

        dispatcher.dispatchPending();

        verify(gateway).upsert(any(SearchDocument.class));
        verify(repository).finalizeSent(eq(1L), any());
    }

    @Test
    void failureSchedulesRetryWithBackoff() {
        SearchIndexOutboxEvent row = row(1);
        Church church = Church.builder().id(42L).name("GRACE").address("A").status("ACTIVE").build();
        when(repository.findNextEligible(any(), eq(10))).thenReturn(List.of(row));
        when(repository.claim(eq(1L), anyString(), any())).thenReturn(1);
        when(repository.findById(1L)).thenReturn(Optional.of(row));
        when(churchRepository.findWithParentById(42L)).thenReturn(Optional.of(church));
        when(documentFactory.church(eq(church), anyLong())).thenReturn(
                new SearchDocument(SearchEntityType.CHURCH, 42L, java.util.Map.of("name", "GRACE"), 100L));
        org.mockito.Mockito.doThrow(new IllegalStateException("elasticsearch down"))
                .when(gateway).upsert(any(SearchDocument.class));

        dispatcher.dispatchPending();

        verify(repository).finalizeFailure(eq(1L), eq("PENDING"), eq(2), any(), anyString());
        verify(metrics).recordDispatchFailure();
    }

    @Test
    void maxAttemptsBecomesTerminalFailure() {
        SearchIndexOutboxEvent row = row(7);
        Church church = Church.builder().id(42L).name("GRACE").address("A").status("ACTIVE").build();
        when(repository.findNextEligible(any(), eq(10))).thenReturn(List.of(row));
        when(repository.claim(eq(1L), anyString(), any())).thenReturn(1);
        when(repository.findById(1L)).thenReturn(Optional.of(row));
        when(churchRepository.findWithParentById(42L)).thenReturn(Optional.of(church));
        when(documentFactory.church(eq(church), anyLong())).thenReturn(
                new SearchDocument(SearchEntityType.CHURCH, 42L, java.util.Map.of("name", "GRACE"), 100L));
        org.mockito.Mockito.doThrow(new IllegalStateException("elasticsearch down"))
                .when(gateway).upsert(any(SearchDocument.class));

        dispatcher.dispatchPending();

        verify(repository).finalizeFailure(eq(1L), eq("FAILED"), eq(8), eq(null), anyString());
        verify(metrics).recordDispatchTerminal();
    }

    @Test
    void versionConflictMessageIsRetriedLikeAnyFailure() {
        SearchIndexOutboxEvent row = row(1);
        Church church = Church.builder().id(42L).name("GRACE").address("A").status("ACTIVE").build();
        when(repository.findNextEligible(any(), eq(10))).thenReturn(List.of(row));
        when(repository.claim(eq(1L), anyString(), any())).thenReturn(1);
        when(repository.findById(1L)).thenReturn(Optional.of(row));
        when(churchRepository.findWithParentById(42L)).thenReturn(Optional.of(church));
        when(documentFactory.church(eq(church), anyLong())).thenReturn(
                new SearchDocument(SearchEntityType.CHURCH, 42L, java.util.Map.of("name", "GRACE"), 100L));
        org.mockito.Mockito.doThrow(new IllegalStateException("version_conflict_engine_exception"))
                .when(gateway).upsert(any(SearchDocument.class));

        dispatcher.dispatchPending();

        verify(repository).finalizeFailure(eq(1L), eq("PENDING"), eq(2), any(), anyString());
        verify(metrics).recordDispatchFailure();
    }
}
