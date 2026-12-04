package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.user.application.service.MemberLinkService;
import com.mikkytrionze.auth.user.application.service.PendingRoleGrantService;
import com.mikkytrionze.auth.user.domain.gateway.UserEventPublisher;
import com.mikkytrionze.auth.user.domain.model.MemberUserLink;
import com.mikkytrionze.auth.user.domain.repository.MemberUserLinkRepository;
import com.mikkytrionze.role.application.dto.UserUpdatedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * T131. The user-updated link is idempotent per {@code (memberId, userId)}, rejects a second
 * pairing in either direction, and publishes the event only on the first committed link.
 */
@ExtendWith(MockitoExtension.class)
class MemberLinkServiceTest {

    @Mock MemberUserLinkRepository repository;
    @Mock UserEventPublisher userEventPublisher;
    @Mock PlatformTransactionManager transactionManager;
    @Mock PendingRoleGrantService pendingRoleGrantService;
    MemberLinkService service;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.lenient().when(transactionManager.getTransaction(any()))
                .thenReturn(new SimpleTransactionStatus());
        service = new MemberLinkService(repository, userEventPublisher, transactionManager,
                pendingRoleGrantService);
    }

    @Test
    void firstLinkPersistsAndPublishesOnce() {
        when(repository.existsByMemberIdAndUserId(10L, 20L)).thenReturn(false);

        MemberLinkService.LinkResult result = service.link(10L, 20L);

        assertTrue(result.linked());
        assertFalse(result.replayed());
        ArgumentCaptor<MemberUserLink> link = ArgumentCaptor.forClass(MemberUserLink.class);
        verify(repository).saveAndFlush(link.capture());
        assertEquals(10L, link.getValue().getMemberId());
        assertEquals(20L, link.getValue().getUserId());
        assertNotNull(link.getValue().getLinkedAt());
        ArgumentCaptor<UserUpdatedEvent> event = ArgumentCaptor.forClass(UserUpdatedEvent.class);
        verify(pendingRoleGrantService).apply(10L, 20L);
        verify(userEventPublisher).publishUserUpdatedEvent(event.capture());
        assertEquals(10L, event.getValue().getMemberId());
        assertEquals(20L, event.getValue().getUserId());
    }

    @Test
    void anExistingLinkIsReplayedWithoutPublishing() {
        when(repository.existsByMemberIdAndUserId(10L, 20L)).thenReturn(true);

        MemberLinkService.LinkResult result = service.link(10L, 20L);

        assertTrue(result.replayed());
        verify(repository, never()).saveAndFlush(any());
        // A replay still finishes grants left pending by an interrupted first attempt.
        verify(pendingRoleGrantService).apply(10L, 20L);
        verify(userEventPublisher, never()).publishUserUpdatedEvent(any());
    }

    @Test
    void aMemberAlreadyLinkedToAnotherUserIsRejected() {
        when(repository.existsByMemberIdAndUserId(10L, 20L)).thenReturn(false);
        when(repository.existsByMemberIdAndUserIdNot(10L, 20L)).thenReturn(true);

        ApiException ex = assertThrows(ApiException.class, () -> service.link(10L, 20L));

        assertEquals("IDENTITY_CONFLICT", ex.getCode());
        assertEquals(409, ex.getStatus().value());
        verify(repository, never()).saveAndFlush(any());
        verify(userEventPublisher, never()).publishUserUpdatedEvent(any());
    }

    @Test
    void aUserAlreadyLinkedToAnotherMemberIsRejected() {
        when(repository.existsByMemberIdAndUserId(10L, 20L)).thenReturn(false);
        when(repository.existsByMemberIdAndUserIdNot(10L, 20L)).thenReturn(false);
        when(repository.existsByUserIdAndMemberIdNot(20L, 10L)).thenReturn(true);

        ApiException ex = assertThrows(ApiException.class, () -> service.link(10L, 20L));

        assertEquals("IDENTITY_CONFLICT", ex.getCode());
        assertEquals(409, ex.getStatus().value());
        verify(repository, never()).saveAndFlush(any());
        verify(userEventPublisher, never()).publishUserUpdatedEvent(any());
    }

    @Test
    void aConcurrentDuplicateIsReplayedWithoutPublishing() {
        when(repository.existsByMemberIdAndUserId(10L, 20L)).thenReturn(false, true);
        when(repository.saveAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("duplicate"));

        MemberLinkService.LinkResult result = service.link(10L, 20L);

        assertTrue(result.replayed());
        verify(pendingRoleGrantService).apply(10L, 20L);
        verify(userEventPublisher, never()).publishUserUpdatedEvent(any());
    }

    @Test
    void aConcurrentConflictingWriteRaisesIdentityConflict() {
        when(repository.existsByMemberIdAndUserId(10L, 20L)).thenReturn(false, false);
        when(repository.saveAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("duplicate"));

        ApiException ex = assertThrows(ApiException.class, () -> service.link(10L, 20L));

        assertEquals("IDENTITY_CONFLICT", ex.getCode());
        verify(userEventPublisher, never()).publishUserUpdatedEvent(any());
    }
}
