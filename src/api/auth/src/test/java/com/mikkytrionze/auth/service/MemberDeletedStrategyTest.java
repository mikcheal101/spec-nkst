package com.mikkytrionze.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.auth.common.application.service.MemberEventIdempotencyService;
import com.mikkytrionze.auth.common.application.strategy.impl.MemberDeletedStrategy;
import com.mikkytrionze.auth.user.application.service.SessionCutoffService;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.MemberUserLink;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.MemberUserLinkRepository;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.member.application.dto.MemberDeletedEvent;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MemberDeletedStrategyTest {

    @Mock private UserRepository userRepository;
    @Mock private MemberUserLinkRepository memberUserLinkRepository;
    @Mock private SessionCutoffService sessionCutoffService;
    @Mock private MemberEventIdempotencyService idempotencyService;

    @InjectMocks
    private MemberDeletedStrategy strategy;

    private MemberDeletedEvent event(Long userId) {
        return MemberDeletedEvent.builder()
                .eventId("evt-deleted-1")
                .memberId(10L)
                .userId(userId)
                .build();
    }

    @Test
    void disablesTheLinkedAccountAndRemovesEveryGrant() {
        User user = User.builder().id(5L).username("admin-a").build();
        user.setCredentialStateVersion(3L);
        when(idempotencyService.shouldProcess("evt-deleted-1")).thenReturn(true);
        when(userRepository.findById(5L)).thenReturn(Optional.of(user));

        strategy.process(event(5L));

        assertEquals(AccountStatus.DISABLED, user.getAccountStatus());
        assertTrue(user.getRoles().isEmpty());
        assertTrue(user.getPermissions().isEmpty());
        assertEquals(4L, user.getCredentialStateVersion());
        verify(userRepository).save(user);
        verify(sessionCutoffService).cutoffUser(user, "MEMBER_DELETED", null, "member-deleted");
        verify(memberUserLinkRepository).deleteByMemberId(10L);
        verify(idempotencyService).markProcessed("evt-deleted-1");
    }

    @Test
    void resolvesTheUserFromTheLinkWhenTheEventHasNoUserId() {
        User user = User.builder().id(6L).username("admin-b").build();
        MemberUserLink link = MemberUserLink.builder().memberId(10L).userId(6L).build();
        when(idempotencyService.shouldProcess("evt-deleted-1")).thenReturn(true);
        when(memberUserLinkRepository.findByMemberId(10L)).thenReturn(Optional.of(link));
        when(userRepository.findById(6L)).thenReturn(Optional.of(user));

        strategy.process(event(null));

        assertEquals(AccountStatus.DISABLED, user.getAccountStatus());
        verify(memberUserLinkRepository).deleteByMemberId(10L);
    }

    @Test
    void theLinkTableWinsOverAStaleUserIdOnTheEvent() {
        User linkedUser = User.builder().id(6L).username("admin-b").build();
        MemberUserLink link = MemberUserLink.builder().memberId(10L).userId(6L).build();
        when(idempotencyService.shouldProcess("evt-deleted-1")).thenReturn(true);
        when(memberUserLinkRepository.findByMemberId(10L)).thenReturn(Optional.of(link));
        when(userRepository.findById(6L)).thenReturn(Optional.of(linkedUser));

        strategy.process(event(99L));

        assertEquals(AccountStatus.DISABLED, linkedUser.getAccountStatus());
        verify(userRepository, never()).findById(99L);
    }

    @Test
    void accountlessMemberOnlyClearsTheStaleLink() {
        when(idempotencyService.shouldProcess("evt-deleted-1")).thenReturn(true);
        when(memberUserLinkRepository.findByMemberId(10L)).thenReturn(Optional.empty());

        strategy.process(event(null));

        verify(memberUserLinkRepository).deleteByMemberId(10L);
        verifyNoInteractions(userRepository, sessionCutoffService);
        verify(idempotencyService).markProcessed("evt-deleted-1");
    }

    @Test
    void redeliveryIsIgnoredAfterTheEventWasProcessed() {
        when(idempotencyService.shouldProcess("evt-deleted-1")).thenReturn(false);

        strategy.process(event(5L));

        verifyNoInteractions(userRepository, memberUserLinkRepository, sessionCutoffService);
        verify(idempotencyService, never()).markProcessed(any());
    }

    @Test
    void supportsOnlyMemberDeletedEvents() {
        assertTrue(strategy.supports(MemberDeletedEvent.class));
        assertFalse(strategy.supports(com.mikkytrionze.member.application.dto.MemberCreatedEvent.class));
    }
}
