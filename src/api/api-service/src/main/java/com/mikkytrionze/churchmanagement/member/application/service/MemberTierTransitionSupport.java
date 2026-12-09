package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.api.response.TierTransitionResponse;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.member.tier.MemberTierChangedEvent;
import com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter;
import com.mikkytrionze.churchmanagement.shared.audit.MemberTierAuditPayload;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import com.mikkytrionze.churchmanagement.shared.exception.TierValidationException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import lombok.RequiredArgsConstructor;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.UUID;

/**
 * Tier transition mechanics: row-locked loads, version checks, target-tier
 * parsing, audit-coupled commits, and after-commit side effects.
 */
@Service
@RequiredArgsConstructor
public class MemberTierTransitionSupport {

    static final String VERSION_CONFLICT = "TIER_VERSION_CONFLICT";
    static final String VERSION_CONFLICT_MESSAGE = "Tier version conflict; re-read and retry";
    static final String NONE_TIER = "NONE";

    private final MemberRepository memberRepository;
    private final TierScopeResolver scopeResolver;
    private final SecurityUtils securityUtils;
    private final TierAuditEmitter auditEmitter;
    private final MemberEventOutbox memberEventOutbox;

    /** Row-locked load with tier-actor, church, and self checks. */
    public Member loadForUpdate(Long targetId, Long churchId) {
        scopeResolver.requireTierActor(churchId);
        Member member = memberRepository.findByIdForUpdate(targetId).orElseThrow(TierDenialProblem::new);
        if (member.getChurch() == null || !churchId.equals(member.getChurch().getId())) {
            throw new TierDenialProblem();
        }
        assertNotSelf(member);
        return member;
    }

    /** Expected version must match the stored version, else 409. */
    public void checkVersion(Member member, Long expectedVersion) {
        Long stored = member.getTierVersion() == null ? 0L : member.getTierVersion();
        if (expectedVersion == null || !expectedVersion.equals(stored)) {
            throw new ConflictException(VERSION_CONFLICT, VERSION_CONFLICT_MESSAGE);
        }
    }

    /** Stored tier defaulting to GUEST when absent. */
    public MemberTier tierOf(Member member) {
        return member.getTier() == null ? MemberTier.GUEST : member.getTier();
    }

    /** Parses a downgrade target. Blank steps one tier down. */
    public MemberTier parseTargetTier(String targetTier, MemberTier current) {
        if (targetTier == null || targetTier.isBlank()) {
            return current == MemberTier.VERIFIED_COMMUNICANT ? MemberTier.STANDARD_MEMBER : MemberTier.GUEST;
        }
        String normalized = targetTier.trim().toUpperCase(java.util.Locale.ROOT).replace(' ', '_');
        if ("STANDARD_MEMBER".equals(normalized) || "STANDARD".equals(normalized)) {
            return MemberTier.STANDARD_MEMBER;
        }
        if ("GUEST".equals(normalized)) {
            return MemberTier.GUEST;
        }
        throw new TierValidationException("Unknown target tier: " + targetTier);
    }

    /** Direct suspend, downgrade, and revoke edges require a reason. No default applies. */
    public String requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new TierValidationException("A reason is required for this operation");
        }
        return reason;
    }

    /** Commits the mutation with its audit row and publishes after commit. */
    public TierTransitionResponse commit(Member member, String before, String after,
                                         String eventType, TierScopeResolver.Actor actor, Long churchId) {
        Long version = (member.getTierVersion() == null ? 0L : member.getTierVersion()) + 1;
        member.setTierVersion(version);
        memberRepository.save(member);
        MemberTierAuditPayload payload = auditEmitter.recordSuccess(
                eventType, actor, churchId, member.getId(), before, after);
        MemberEventOutbox.Enqueued enqueued = memberEventOutbox.enqueueTierChanged(member.getId(),
                MemberTierChangedEvent.builder()
                        .eventId(UUID.randomUUID().toString())
                        .memberId(member.getId())
                        .churchId(churchId)
                        .beforeTier(before)
                        .afterTier(after)
                        .version(version)
                        .correlationId(payload.getCorrelationId())
                        .occurredAt(Instant.now())
                        .build());
        dispatchAfterCommit(enqueued.id());
        return TierTransitionResponse.builder()
                .memberId(member.getId() == null ? null : String.valueOf(member.getId()))
                .churchId(churchId == null ? null : String.valueOf(churchId))
                .beforeTier(before)
                .afterTier(after)
                .version(version)
                .correlationId(payload.getCorrelationId())
                .build();
    }

    private void assertNotSelf(Member member) {
        if (securityUtils.isSuperAdmin()) {
            return;
        }
        Member actor = securityUtils.getCurrentMemberOrNull();
        if (actor == null || actor.getId() == null) {
            return;
        }
        if (member.getId() != null && member.getId().equals(actor.getId())) {
            throw new TierDenialProblem();
        }
    }

    private void dispatchAfterCommit(Long outboxId) {
        if (outboxId == null || !TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    memberEventOutbox.dispatch(outboxId);
                } catch (RuntimeException brokerFailure) {
                    LoggerFactory.getLogger(MemberTierTransitionSupport.class)
                            .warn("Tier outbox dispatch deferred: {}", brokerFailure.getMessage());
                }
            }
        });
    }
}
