package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.application.service.MemberEventIdempotencyService;
import com.mikkytrionze.auth.common.domain.model.MemberProcessedEvent;
import com.mikkytrionze.auth.common.domain.repository.MemberProcessedEventRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * T131. A consumed member-created event is processed at most once; the marker is written in its
 * own transaction and a concurrent duplicate is swallowed.
 */
@ExtendWith(MockitoExtension.class)
class MemberEventIdempotencyServiceTest {

    @Mock MemberProcessedEventRepository repository;
    @InjectMocks MemberEventIdempotencyService service;

    @Test
    void missingOrBlankEventIdsAreAlwaysProcessed() {
        assertTrue(service.shouldProcess(null));
        assertTrue(service.shouldProcess(""));
        assertTrue(service.shouldProcess("   "));
        verify(repository, never()).existsById(any());
    }

    @Test
    void aKnownEventIsNotProcessedAgain() {
        when(repository.existsById("evt-1")).thenReturn(true);

        assertFalse(service.shouldProcess("evt-1"));
    }

    @Test
    void anUnknownEventIsProcessed() {
        when(repository.existsById("evt-2")).thenReturn(false);

        assertTrue(service.shouldProcess("evt-2"));
    }

    @Test
    void marksAnUnseenEventProcessed() {
        when(repository.existsById("evt-3")).thenReturn(false);

        service.markProcessed("evt-3");

        ArgumentCaptor<MemberProcessedEvent> marker = ArgumentCaptor.forClass(MemberProcessedEvent.class);
        verify(repository).saveAndFlush(marker.capture());
        assertEquals("evt-3", marker.getValue().getEventId());
        assertNotNull(marker.getValue().getProcessedAt());
    }

    @Test
    void doesNotRewriteAnAlreadyMarkedEvent() {
        when(repository.existsById("evt-4")).thenReturn(true);

        service.markProcessed("evt-4");

        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void missingOrBlankEventIdsAreNeverMarked() {
        service.markProcessed(null);
        service.markProcessed("");
        service.markProcessed("  ");

        verify(repository, never()).existsById(any());
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void aConcurrentDuplicateIsSwallowed() {
        when(repository.existsById("evt-5")).thenReturn(false);
        when(repository.saveAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("duplicate"));

        service.markProcessed("evt-5");

        verify(repository).saveAndFlush(any());
    }
}
