package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.user.domain.gateway.UserEventPublisher;
import com.mikkytrionze.auth.user.domain.model.MemberUserLink;
import com.mikkytrionze.auth.user.domain.repository.MemberUserLinkRepository;
import com.mikkytrionze.role.application.dto.UserUpdatedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;

/**
 * The single publisher of {@code user-updated}. The link is one-to-one in both directions:
 * a repeat of the same {@code (memberId, userId)} reports {@code replayed = true} without
 * publishing again, while a link that would attach a second account to the member (or a
 * second member to the account) is rejected as an identity conflict.
 *
 * <p>The insert runs in its own {@code REQUIRES_NEW} transaction so a duplicate-key race can
 * be detected and translated into {@code replayed = true} without poisoning the caller's
 * transaction (a rollback-only flush is not recoverable in place).</p>
 */
@Service
@RequiredArgsConstructor
public class MemberLinkService {

    private final MemberUserLinkRepository repository;
    private final UserEventPublisher userEventPublisher;
    private final PlatformTransactionManager transactionManager;
    private final PendingRoleGrantService pendingRoleGrantService;

    public LinkResult link(Long memberId, Long userId) {
        if (repository.existsByMemberIdAndUserId(memberId, userId)) {
            // A previous attempt may have committed the link and then failed before applying its
            // deferred grants. Applying is idempotent and deletes each grant once, so a replay
            // finishes the interrupted work instead of stranding the role forever.
            pendingRoleGrantService.apply(memberId, userId);
            return new LinkResult(userId, memberId, true, true);
        }
        if (repository.existsByMemberIdAndUserIdNot(memberId, userId)) {
            throw new ApiException(HttpStatus.CONFLICT, "IDENTITY_CONFLICT",
                    "This member is already linked to another user account");
        }
        if (repository.existsByUserIdAndMemberIdNot(userId, memberId)) {
            throw new ApiException(HttpStatus.CONFLICT, "IDENTITY_CONFLICT",
                    "This user account is already linked to another member");
        }
        try {
            insertInNewTransaction(memberId, userId);
        } catch (DataIntegrityViolationException alreadyLinked) {
            // A concurrent writer won the race. If it wrote the same pair this is an idempotent
            // replay; if it wrote a different pairing the caller must resolve the conflict.
            if (repository.existsByMemberIdAndUserId(memberId, userId)) {
                pendingRoleGrantService.apply(memberId, userId);
                return new LinkResult(userId, memberId, true, true);
            }
            throw new ApiException(HttpStatus.CONFLICT, "IDENTITY_CONFLICT",
                    "The member or user account is already linked");
        }
        // A role granted while the member had no login is applied now, exactly once, before the
        // link is announced. Successful application deletes the grant, so a later replay cannot
        // re-add a role that an administrator has since removed.
        pendingRoleGrantService.apply(memberId, userId);
        userEventPublisher.publishUserUpdatedEvent(UserUpdatedEvent.builder()
                .memberId(memberId)
                .userId(userId)
                .build());
        return new LinkResult(userId, memberId, true, false);
    }

    private void insertInNewTransaction(Long memberId, Long userId) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        template.executeWithoutResult(status -> repository.saveAndFlush(MemberUserLink.builder()
                .memberId(memberId)
                .userId(userId)
                .linkedAt(Instant.now())
                .build()));
    }

    public record LinkResult(Long userId, Long memberId, boolean linked, boolean replayed) {
    }
}
