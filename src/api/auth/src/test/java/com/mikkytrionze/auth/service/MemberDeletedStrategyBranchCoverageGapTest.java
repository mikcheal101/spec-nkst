package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.application.service.MemberEventIdempotencyService;
import com.mikkytrionze.auth.common.application.strategy.impl.MemberDeletedStrategy;
import com.mikkytrionze.auth.user.application.service.SessionCutoffService;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.MemberUserLinkRepository;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.member.application.dto.MemberDeletedEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Branch-gap cover for {@link MemberDeletedStrategy}: when a transaction synchronization is
 * active, the dedup marker must be deferred until after commit instead of written inline.
 */
@ExtendWith(MockitoExtension.class)
class MemberDeletedStrategyBranchCoverageGapTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private MemberUserLinkRepository memberUserLinkRepository;

    @Mock
    private SessionCutoffService sessionCutoffService;

    @Mock
    private MemberEventIdempotencyService idempotencyService;

    @InjectMocks
    private MemberDeletedStrategy strategy;

    @Test
    void dedupMarkerIsDeferredUntilAfterCommitWhenSynchronizationIsActive() {
        User user = User.builder().id(5L).username("offboard-me").build();
        user.setCredentialStateVersion(1L);
        when(idempotencyService.shouldProcess("evt-sync")).thenReturn(true);
        when(memberUserLinkRepository.findByMemberId(10L)).thenReturn(Optional.empty());
        when(userRepository.findById(5L)).thenReturn(Optional.of(user));

        TransactionSynchronizationManager.initSynchronization();
        try {
            strategy.process(MemberDeletedEvent.builder()
                    .eventId("evt-sync")
                    .memberId(10L)
                    .userId(5L)
                    .build());

            assertEquals(AccountStatus.DISABLED, user.getAccountStatus());
            verify(idempotencyService, never()).markProcessed("evt-sync");
            assertEquals(1, TransactionSynchronizationManager.getSynchronizations().size());

            for (TransactionSynchronization synchronization
                    : TransactionSynchronizationManager.getSynchronizations()) {
                synchronization.afterCommit();
            }

            verify(idempotencyService).markProcessed("evt-sync");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
