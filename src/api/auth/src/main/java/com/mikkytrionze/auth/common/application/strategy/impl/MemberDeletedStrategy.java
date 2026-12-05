package com.mikkytrionze.auth.common.application.strategy.impl;

import com.mikkytrionze.auth.common.application.service.MemberEventIdempotencyService;
import com.mikkytrionze.auth.common.application.strategy.KafkaEventStrategy;
import com.mikkytrionze.auth.user.application.service.SessionCutoffService;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.MemberUserLink;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.MemberUserLinkRepository;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.member.application.dto.MemberDeletedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.HashSet;

/**
 * Offboarding consumer for deleted members. The linked login is disabled, all roles and direct
 * permissions are cleared, the credential/permission epochs are advanced, every session is cut,
 * and the one-to-one link is removed. This closes the window where a removed church administrator
 * could keep signing in and exercising governance APIs.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MemberDeletedStrategy implements KafkaEventStrategy<MemberDeletedEvent> {

    private final UserRepository userRepository;
    private final MemberUserLinkRepository memberUserLinkRepository;
    private final SessionCutoffService sessionCutoffService;
    private final MemberEventIdempotencyService idempotencyService;

    @Override
    @Transactional
    public void process(MemberDeletedEvent event) {
        String eventId = event.getEventId();
        if (!idempotencyService.shouldProcess(eventId)) {
            log.info("Ignoring already-processed member-deleted event {}", eventId);
            return;
        }

        User user = resolveUser(event);
        if (user == null) {
            log.info("No linked account for deleted member {}; clearing any stale link", event.getMemberId());
            memberUserLinkRepository.deleteByMemberId(event.getMemberId());
            markProcessedAfterCommit(eventId);
            return;
        }

        user.setAccountStatus(AccountStatus.DISABLED);
        user.setRoles(new HashSet<>());
        user.setPermissions(new HashSet<>());
        user.setCredentialStateVersion(user.getCredentialStateVersion() + 1);
        userRepository.save(user);
        // Advances permissionEpoch and revokes every active refresh token.
        sessionCutoffService.cutoffUser(user, "MEMBER_DELETED", null, "member-deleted");
        memberUserLinkRepository.deleteByMemberId(event.getMemberId());
        markProcessedAfterCommit(eventId);
        log.info("Offboarded account {} for deleted member {}", user.getId(), event.getMemberId());
    }

    /**
     * The dedup marker must not commit before the offboarding transaction. Committing it inside
     * the same unit would either be rolled back with the offboarding or, with a separate
     * transaction, suppress a retry after a rollback. Writing it post-commit keeps redelivery
     * safe while leaving a crash window that the idempotent disable/clear/cut operations absorb.
     */
    private void markProcessedAfterCommit(String eventId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    idempotencyService.markProcessed(eventId);
                }
            });
        } else {
            idempotencyService.markProcessed(eventId);
        }
    }

    private User resolveUser(MemberDeletedEvent event) {
        // The link table is authoritative: a stale or copied userId on the member row must not
        // let a delete disable read as though it targeted that account.
        User linked = memberUserLinkRepository.findByMemberId(event.getMemberId())
                .map(MemberUserLink::getUserId)
                .flatMap(userRepository::findById)
                .orElse(null);
        if (linked != null) {
            return linked;
        }
        if (event.getUserId() != null) {
            return userRepository.findById(event.getUserId()).orElse(null);
        }
        return null;
    }

    @Override
    public boolean supports(Class<?> clazz) {
        return MemberDeletedEvent.class.equals(clazz);
    }
}
