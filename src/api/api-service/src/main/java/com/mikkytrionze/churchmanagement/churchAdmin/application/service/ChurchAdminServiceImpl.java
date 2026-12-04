package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.service.ChurchAdminService;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChurchAdminServiceImpl implements ChurchAdminService {

    private final MemberRepository memberRepository;
    private final ChurchRepository churchRepository;
    private final ChurchAdminEventOutbox churchAdminEventOutbox;
    private final SelfTargetGuard selfTargetGuard;
    private final SecurityUtils securityUtils;

    @Override
    @Transactional
    public Boolean setChurchAdmin(Long memberId) throws ResourceNotFoundException {

        // A1 precedence: reject a self-target before any scope lookup or isAdmin change.
        selfTargetGuard.assertNotSelfMember(memberId);

        // 1. Get the member.
        String exception = String.format("Member not found with id: %s", memberId);
        Member newAdmin = this.memberRepository
                .findById(memberId)
                .orElseThrow(() -> new ResourceNotFoundException(exception));

        // 2. The target church must be in the caller's managed scope (403 AUTHZ_FORBIDDEN).
        securityUtils.assertChurchScope(newAdmin.getChurch().getId());

        // 3. Serialize concurrent promotions for this church. Without the row lock two requests
        // can both see no existing admin and both promote; without the transaction a failure
        // between the downgrade and the upgrade leaves the church with two admins or none.
        Long churchId = newAdmin.getChurch().getId();
        churchRepository.findByIdForUpdate(churchId)
                .orElseThrow(() -> new ResourceNotFoundException("Church", churchId));

        // 4. Ensure that the church has no other admin, downgrading atomically in this transaction.
        this.memberRepository
                .findByChurchIdAndIsAdminTrue(churchId)
                .ifPresent(existingAdmin -> {
                    if (!existingAdmin.getId().equals(newAdmin.getId())) {
                        log.info("Downgrading existing admin: {}", existingAdmin.getId());
                        existingAdmin.setAdmin(Boolean.FALSE);
                        this.memberRepository.save(existingAdmin);
                        publishRoleEvent(false, churchId, existingAdmin.getUserId());
                    }
                });

        // 5. Upgrade the new member.
        log.info("Promoting the new admin: {}", newAdmin.getId());
        newAdmin.setAdmin(Boolean.TRUE);
        this.memberRepository.save(newAdmin);
        publishRoleEvent(true, churchId, newAdmin.getUserId());
        return true;
    }

    /**
     * Enqueue participates in the caller's transaction; the Kafka dispatch is registered for
     * after commit. A failed enqueue rolls the whole promotion back, and a failed post-commit
     * publish leaves the outbox row PENDING for the scheduled relay.
     */
    private void publishRoleEvent(boolean activate, Long churchId, Long userId) {
        if (userId == null) {
            return;
        }
        Long outboxId = churchAdminEventOutbox.enqueueChurchAdminUpdated(activate, churchId, userId);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        churchAdminEventOutbox.dispatch(outboxId);
                    } catch (RuntimeException brokerFailure) {
                        // The row stays PENDING for the relay; a broker hiccup must not turn a
                        // committed promotion into a failed response.
                        log.warn("Church-admin outbox dispatch deferred for event {}: {}",
                                outboxId, brokerFailure.getMessage());
                    }
                }
            });
        } else {
            churchAdminEventOutbox.dispatch(outboxId);
        }
    }

    @Override
    public Boolean churchHasAdmin(Long churchId) throws ResourceNotFoundException {
        // 1. Get the church
        this.churchRepository.findById(churchId)
                .orElseThrow(() -> new ResourceNotFoundException("Church not found with id: " + churchId));

        // 2. Check for the admin
        Optional<Member> churchAdmin = this.memberRepository.findByChurchIdAndIsAdminTrue(churchId);

        // 3. true if present
        return churchAdmin.isPresent();
    }
}
