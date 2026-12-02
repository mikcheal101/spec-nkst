package com.mikkytrionze.churchmanagement.search.application;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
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
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/** T042/T064/T065 - remaining outbox state-machine branches. */
@ExtendWith(MockitoExtension.class)
class SearchOutboxDispatcherBranchesTest {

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

    private SearchIndexOutboxEvent row(SearchEntityType type, SearchIndexEventType eventType, Integer attempts) {
        return SearchIndexOutboxEvent.builder()
                .id(1L).eventId("e").schemaVersion(1)
                .eventType(eventType).entityType(type)
                .entityId(42L).documentVersion(100L).status(SearchOutboxStatus.IN_PROGRESS)
                .attempts(attempts).createdAt(Instant.now()).build();
    }

    private void claimed(SearchIndexOutboxEvent row) {
        when(repository.findNextEligible(any(), eq(10))).thenReturn(List.of(row));
        when(repository.claim(eq(1L), anyString(), any())).thenReturn(1);
        when(repository.findById(1L)).thenReturn(Optional.of(row));
    }

    @Test
    void deletedMemberBecomesADelete() {
        SearchIndexOutboxEvent row = row(SearchEntityType.MEMBER, SearchIndexEventType.UPSERT, 0);
        claimed(row);
        Member deleted = Member.builder().id(42L).deleted(true).build();
        when(memberRepository.findWithChurchById(42L)).thenReturn(Optional.of(deleted));

        dispatcher.dispatchPending();

        verify(gateway).delete(SearchEntityType.MEMBER, 42L, 100L);
    }

    @Test
    void emptyBatchRecordsPendingGauge() {
        when(repository.findNextEligible(any(), eq(10))).thenReturn(List.of());
        when(repository.countByStatus(SearchOutboxStatus.PENDING)).thenReturn(4L);

        dispatcher.dispatchPending();

        verify(metrics).recordOutboxPending(4L);
    }

    @Test
    void nullBatchAlsoRecordsPendingGauge() {
        when(repository.findNextEligible(any(), eq(10))).thenReturn(null);
        when(repository.countByStatus(SearchOutboxStatus.PENDING)).thenReturn(0L);

        dispatcher.dispatchPending();

        verify(metrics).recordOutboxPending(0L);
    }

    @Test
    void unclaimedRowIsSkipped() {
        SearchIndexOutboxEvent row = row(SearchEntityType.CHURCH, SearchIndexEventType.UPSERT, 0);
        when(repository.findNextEligible(any(), eq(10))).thenReturn(List.of(row));
        when(repository.claim(eq(1L), anyString(), any())).thenReturn(0);

        dispatcher.dispatchPending();

        verify(repository, never()).findById(1L);
    }

    @Test
    void missingRowAfterClaimIsSkipped() {
        SearchIndexOutboxEvent row = row(SearchEntityType.CHURCH, SearchIndexEventType.UPSERT, 0);
        when(repository.findNextEligible(any(), eq(10))).thenReturn(List.of(row));
        when(repository.claim(eq(1L), anyString(), any())).thenReturn(1);
        when(repository.findById(1L)).thenReturn(Optional.empty());

        dispatcher.dispatchPending();

        verify(gateway, never()).upsert(any());
    }

    @Test
    void deleteEventDeletesWithoutHydration() {
        SearchIndexOutboxEvent row = row(SearchEntityType.CHURCH, SearchIndexEventType.DELETE, 0);
        claimed(row);

        dispatcher.dispatchPending();

        verify(gateway).delete(SearchEntityType.CHURCH, 42L, 100L);
        verify(repository).finalizeSent(eq(1L), any());
    }

    @Test
    void missingOrDeletedChurchBecomesADelete() {
        SearchIndexOutboxEvent row = row(SearchEntityType.CHURCH, SearchIndexEventType.UPSERT, 0);
        claimed(row);
        when(churchRepository.findWithParentById(42L)).thenReturn(Optional.empty());

        dispatcher.dispatchPending();

        verify(gateway).delete(SearchEntityType.CHURCH, 42L, 100L);

        Church deleted = Church.builder().id(42L).deleted(true).build();
        when(churchRepository.findWithParentById(42L)).thenReturn(Optional.of(deleted));
        dispatcher.dispatchPending();

        verify(gateway, org.mockito.Mockito.times(2)).delete(SearchEntityType.CHURCH, 42L, 100L);
    }

    @Test
    void memberUpsertHydratesAndMissingMemberDeletes() {
        SearchIndexOutboxEvent row = row(SearchEntityType.MEMBER, SearchIndexEventType.UPSERT, 0);
        claimed(row);
        Member member = Member.builder().id(42L).firstName("Ada").lastName("Okafor").build();
        when(memberRepository.findWithChurchById(42L)).thenReturn(Optional.of(member));
        when(documentFactory.member(eq(member), anyLong()))
                .thenReturn(new SearchDocument(SearchEntityType.MEMBER, 42L, Map.of("fullName", "Ada Okafor"), 100L));

        dispatcher.dispatchPending();

        verify(gateway).upsert(any(SearchDocument.class));

        when(memberRepository.findWithChurchById(42L)).thenReturn(Optional.empty());
        dispatcher.dispatchPending();

        verify(gateway).delete(SearchEntityType.MEMBER, 42L, 100L);
    }

    @Test
    void unknownFailureMessageAndLongMessagesAreHandled() {
        SearchIndexOutboxEvent row = row(SearchEntityType.CHURCH, SearchIndexEventType.UPSERT, 0);
        claimed(row);
        Church church = Church.builder().id(42L).name("GRACE").build();
        when(churchRepository.findWithParentById(42L)).thenReturn(Optional.of(church));
        when(documentFactory.church(eq(church), anyLong()))
                .thenReturn(new SearchDocument(SearchEntityType.CHURCH, 42L, Map.of(), 100L));
        doThrow(new IllegalStateException()).when(gateway).upsert(any(SearchDocument.class));

        dispatcher.dispatchPending();

        verify(repository).finalizeFailure(eq(1L), eq("PENDING"), eq(1), any(), eq("unknown dispatch failure"));

        String longMessage = "x".repeat(600);
        doThrow(new IllegalStateException(longMessage)).when(gateway).upsert(any(SearchDocument.class));
        dispatcher.dispatchPending();

        verify(repository).finalizeFailure(eq(1L), eq("PENDING"), eq(1), any(),
                eq(longMessage.substring(0, 512)));
    }

    @Test
    void nullAttemptsCountsAsZero() {
        SearchIndexOutboxEvent row = row(SearchEntityType.CHURCH, SearchIndexEventType.UPSERT, null);
        claimed(row);
        Church church = Church.builder().id(42L).name("GRACE").build();
        when(churchRepository.findWithParentById(42L)).thenReturn(Optional.of(church));
        when(documentFactory.church(eq(church), anyLong()))
                .thenReturn(new SearchDocument(SearchEntityType.CHURCH, 42L, Map.of(), 100L));
        doThrow(new IllegalStateException("boom")).when(gateway).upsert(any(SearchDocument.class));

        dispatcher.dispatchPending();

        verify(repository).finalizeFailure(eq(1L), eq("PENDING"), eq(1), any(), eq("boom"));
    }

    @Test
    void dispatchCycleFailureIsLoggedAndSwallowed() {
        when(repository.reclaimExpired(any())).thenThrow(new IllegalStateException("db down"));

        dispatcher.dispatchPending();

        verify(repository, never()).findNextEligible(any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void eventListenersDelegateToDispatch() {
        when(repository.findNextEligible(any(), eq(10))).thenReturn(List.of());
        when(repository.countByStatus(SearchOutboxStatus.PENDING)).thenReturn(0L);

        dispatcher.afterCommit(new com.mikkytrionze.churchmanagement.search.application.SearchIndexEnqueuedEvent(
                SearchEntityType.CHURCH, 1L));

        // The listener offloads to the interactive dispatch thread, so await it before
        // asserting that the scheduled worker ran the same cycle.
        verify(repository, timeout(5000)).reclaimExpired(any());
        dispatcher.scheduledDispatch();

        verify(repository, org.mockito.Mockito.atLeast(2)).reclaimExpired(any());
    }
}
