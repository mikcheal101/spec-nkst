package com.mikkytrionze.churchmanagement.search.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.infrastructure.persistence.SearchIndexOutboxEvent;
import com.mikkytrionze.churchmanagement.search.infrastructure.persistence.SearchIndexOutboxRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

/** T020 - durable outbox enqueue with monotonic versions and safe trace ids. */
@ExtendWith(MockitoExtension.class)
class SearchOutboxServiceTest {

    @Mock private SearchIndexOutboxRepository repository;
    @Mock private ApplicationEventPublisher eventPublisher;

    @InjectMocks private SearchOutboxService service;

    @Test
    void upsertUsesTheRequestedVersionWhenItIsNewer() {
        when(repository.findMaxDocumentVersion(SearchEntityType.CHURCH, 1L)).thenReturn(Optional.of(5L));

        service.enqueueUpsert(SearchEntityType.CHURCH, 1L, 9L, "trace-1");

        ArgumentCaptor<Long> version = ArgumentCaptor.forClass(Long.class);
        verify(repository).insertOrBumpDuplicate(any(), eq("UPSERT"), eq("CHURCH"), eq(1L),
                version.capture(), eq("trace-1"), any(Instant.class));
        assertThat(version.getValue()).isEqualTo(9L);
        verify(eventPublisher).publishEvent(any(Object.class));
    }

    @Test
    void staleVersionIsBumpedToPreserveMonotonicity() {
        when(repository.findMaxDocumentVersion(SearchEntityType.MEMBER, 2L)).thenReturn(Optional.of(5L));

        service.enqueueDelete(SearchEntityType.MEMBER, 2L, 3L, null);

        ArgumentCaptor<Long> version = ArgumentCaptor.forClass(Long.class);
        verify(repository).insertOrBumpDuplicate(any(), eq("DELETE"), eq("MEMBER"), eq(2L),
                version.capture(), eq(null), any(Instant.class));
        assertThat(version.getValue()).isEqualTo(6L);
    }

    @Test
    void firstEventKeepsTheRequestedVersion() {
        when(repository.findMaxDocumentVersion(SearchEntityType.CHURCH, 1L)).thenReturn(Optional.empty());

        service.enqueueUpsert(SearchEntityType.CHURCH, 1L, 0L, "trace");

        ArgumentCaptor<Long> version = ArgumentCaptor.forClass(Long.class);
        verify(repository).insertOrBumpDuplicate(any(), any(), any(), any(), version.capture(), any(), any());
        assertThat(version.getValue()).isZero();
    }

    @Test
    void lockedLatestVersionSerializesConcurrentAllocation() {
        when(repository.lockLatest(eq(SearchEntityType.CHURCH), eq(1L), any()))
                .thenReturn(List.of(SearchIndexOutboxEvent.builder().documentVersion(10L).build()));

        service.enqueueUpsert(SearchEntityType.CHURCH, 1L, 9L, "trace");

        ArgumentCaptor<Long> version = ArgumentCaptor.forClass(Long.class);
        verify(repository).insertOrBumpDuplicate(any(), eq("UPSERT"), eq("CHURCH"), eq(1L),
                version.capture(), eq("trace"), any(Instant.class));
        assertThat(version.getValue()).isEqualTo(11L);
    }

    @Test
    void nullLockedResultFallsBackToTheMaximumVersion() {
        when(repository.lockLatest(eq(SearchEntityType.CHURCH), eq(1L), any())).thenReturn(null);
        when(repository.findMaxDocumentVersion(SearchEntityType.CHURCH, 1L)).thenReturn(Optional.of(4L));

        service.enqueueUpsert(SearchEntityType.CHURCH, 1L, 4L, "trace");

        ArgumentCaptor<Long> version = ArgumentCaptor.forClass(Long.class);
        verify(repository).insertOrBumpDuplicate(any(), eq("UPSERT"), eq("CHURCH"), eq(1L),
                version.capture(), eq("trace"), any(Instant.class));
        assertThat(version.getValue()).isEqualTo(5L);
    }

    @Test
    void traceIdIsTruncatedToSixtyFourCharacters() {
        when(repository.findMaxDocumentVersion(SearchEntityType.CHURCH, 1L)).thenReturn(Optional.empty());

        service.enqueueUpsert(SearchEntityType.CHURCH, 1L, 1L, "x".repeat(100));

        ArgumentCaptor<String> trace = ArgumentCaptor.forClass(String.class);
        verify(repository).insertOrBumpDuplicate(any(), any(), any(), any(), anyLong(), trace.capture(), any());
        assertThat(trace.getValue()).hasSize(64);
    }

    @Test
    void requeueFailedResetsTerminalRows() {
        when(repository.requeueFailed()).thenReturn(3);

        assertThat(service.requeueFailed()).isEqualTo(3);

        verify(repository).requeueFailed();
    }

    @Test
    void requeueFailedWithNoTerminalRowsIsANoOp() {
        when(repository.requeueFailed()).thenReturn(0);

        assertThat(service.requeueFailed()).isZero();

        verify(repository).requeueFailed();
    }

    @Test
    void invalidIdentifiersOrVersionsAreRejected() {
        assertThatThrownBy(() -> service.enqueueUpsert(null, 1L, 1L, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.enqueueUpsert(SearchEntityType.CHURCH, null, 1L, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.enqueueUpsert(SearchEntityType.CHURCH, 1L, -1L, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
