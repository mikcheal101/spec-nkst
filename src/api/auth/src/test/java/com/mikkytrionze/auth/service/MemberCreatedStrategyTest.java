package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.application.service.MemberEventIdempotencyService;
import com.mikkytrionze.auth.common.application.strategy.impl.MemberCreatedStrategy;
import com.mikkytrionze.auth.common.application.strategy.impl.MemberLinkRetryExhaustedException;
import com.mikkytrionze.auth.user.application.service.CanonicalUsernameResolver;
import com.mikkytrionze.auth.user.application.service.MemberLinkService;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.member.application.dto.MemberCreatedEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MemberCreatedStrategyTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private CanonicalUsernameResolver canonicalUsernameResolver;

    @Mock
    private MemberLinkService memberLinkService;

    @Mock
    private MemberEventIdempotencyService idempotencyService;

    @InjectMocks
    private MemberCreatedStrategy memberCreatedStrategy;

    @Test
    void process_linksExistingAccountAndMarksEventProcessed() {
        MemberCreatedEvent event = MemberCreatedEvent.builder()
                .eventId("evt-1")
                .memberId(10L)
                .username("new-member")
                .roles(List.of("MEMBER_UNBAPTISED"))
                .build();
        User existingUser = User.builder().id(5L).username("new-member").provisionedMemberId(10L).build();

        when(idempotencyService.shouldProcess("evt-1")).thenReturn(true);
        when(canonicalUsernameResolver.resolve("new-member")).thenReturn("new-member");
        when(userRepository.findByUsername("new-member")).thenReturn(Optional.of(existingUser));

        memberCreatedStrategy.process(event);

        verify(memberLinkService).link(10L, 5L);
        verify(idempotencyService).markProcessed("evt-1");
    }

    @Test
    void process_refusesToAutoLinkAnAccountNotProvisionedForThisMember() {
        MemberCreatedEvent event = MemberCreatedEvent.builder()
                .eventId("evt-guard")
                .memberId(10L)
                .username("existing-admin")
                .build();
        User accountOnly = User.builder().id(6L).username("existing-admin").build();

        when(idempotencyService.shouldProcess("evt-guard")).thenReturn(true);
        when(canonicalUsernameResolver.resolve("existing-admin")).thenReturn("existing-admin");
        when(userRepository.findByUsername("existing-admin")).thenReturn(Optional.of(accountOnly));

        memberCreatedStrategy.process(event);

        verify(memberLinkService, never()).link(any(), any());
        verify(idempotencyService, never()).markProcessed("evt-guard");
    }

    @Test
    void process_ignoresAlreadyProcessedEvent() {
        MemberCreatedEvent event = MemberCreatedEvent.builder()
                .eventId("evt-2")
                .memberId(10L)
                .username("new-member")
                .build();

        when(idempotencyService.shouldProcess("evt-2")).thenReturn(false);

        memberCreatedStrategy.process(event);

        verifyNoInteractions(canonicalUsernameResolver, memberLinkService);
        verify(idempotencyService, never()).markProcessed("evt-2");
    }

    @Test
    void process_throwsWhenAccountWasNeverProvisioned() {
        MemberCreatedEvent event = MemberCreatedEvent.builder()
                .eventId("evt-3")
                .memberId(10L)
                .username("missing-member")
                .build();

        when(idempotencyService.shouldProcess("evt-3")).thenReturn(true);
        when(canonicalUsernameResolver.resolve("missing-member")).thenReturn("missing-member");
        when(userRepository.findByUsername("missing-member")).thenReturn(Optional.empty());

        assertThrows(MemberLinkRetryExhaustedException.class, () -> memberCreatedStrategy.process(event));
        verifyNoInteractions(memberLinkService);
        verify(idempotencyService, never()).markProcessed("evt-3");
    }

    @Test
    void supports_withMemberCreatedEvent_returnsTrue() {
        assertTrue(memberCreatedStrategy.supports(MemberCreatedEvent.class));
    }

    @Test
    void supports_withOtherClass_returnsFalse() {
        assertFalse(memberCreatedStrategy.supports(String.class));
    }
}
