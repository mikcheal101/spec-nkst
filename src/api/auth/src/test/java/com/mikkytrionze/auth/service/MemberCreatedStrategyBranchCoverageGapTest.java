package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.application.service.MemberEventIdempotencyService;
import com.mikkytrionze.auth.common.application.strategy.impl.MemberCreatedStrategy;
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

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Branch-gap cover for {@link MemberCreatedStrategy}: an account provisioned for a different
 * member must never be auto-linked to the incoming member event.
 */
@ExtendWith(MockitoExtension.class)
class MemberCreatedStrategyBranchCoverageGapTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private CanonicalUsernameResolver canonicalUsernameResolver;

    @Mock
    private MemberLinkService memberLinkService;

    @Mock
    private MemberEventIdempotencyService idempotencyService;

    @InjectMocks
    private MemberCreatedStrategy strategy;

    @Test
    void refusesToAutoLinkAnAccountProvisionedForADifferentMember() {
        MemberCreatedEvent event = MemberCreatedEvent.builder()
                .eventId("evt-moved")
                .memberId(10L)
                .username("moved-member")
                .build();
        User provisionedElsewhere = User.builder()
                .id(7L)
                .username("moved-member")
                .provisionedMemberId(11L)
                .build();

        when(idempotencyService.shouldProcess("evt-moved")).thenReturn(true);
        when(canonicalUsernameResolver.resolve("moved-member")).thenReturn("moved-member");
        when(userRepository.findByUsername("moved-member"))
                .thenReturn(Optional.of(provisionedElsewhere));

        strategy.process(event);

        verify(memberLinkService, never()).link(any(), any());
        verify(idempotencyService, never()).markProcessed("evt-moved");
    }
}
