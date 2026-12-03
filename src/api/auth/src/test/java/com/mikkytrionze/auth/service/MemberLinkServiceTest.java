package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.user.application.service.MemberLinkService;
import com.mikkytrionze.auth.user.domain.gateway.UserEventPublisher;
import com.mikkytrionze.auth.user.domain.model.MemberUserLink;
import com.mikkytrionze.auth.user.domain.repository.MemberUserLinkRepository;
import com.mikkytrionze.role.application.dto.UserUpdatedEvent;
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
 * T131. The user-updated link is idempotent per {@code (memberId, userId)} and publishes the
 * event only on the first committed link.
 */
@ExtendWith(MockitoExtension.class)
class MemberLinkServiceTest {

    @Mock MemberUserLinkRepository repository;
    @Mock UserEventPublisher userEventPublisher;
    @InjectMocks MemberLinkService service;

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
        verify(userEventPublisher, never()).publishUserUpdatedEvent(any());
    }

    @Test
    void aConcurrentDuplicateIsReplayedWithoutPublishing() {
        when(repository.existsByMemberIdAndUserId(10L, 20L)).thenReturn(false);
        when(repository.saveAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("duplicate"));

        MemberLinkService.LinkResult result = service.link(10L, 20L);

        assertTrue(result.replayed());
        verify(userEventPublisher, never()).publishUserUpdatedEvent(any());
    }
}
