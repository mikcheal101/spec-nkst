package com.mikkytrionze.auth.common.application.strategy.impl;

import com.mikkytrionze.auth.common.application.service.MemberEventIdempotencyService;
import com.mikkytrionze.auth.common.application.service.SensitiveLogRedactor;
import com.mikkytrionze.auth.common.application.strategy.KafkaEventStrategy;
import com.mikkytrionze.auth.user.application.service.CanonicalUsernameResolver;
import com.mikkytrionze.auth.user.application.service.MemberLinkService;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.member.application.dto.MemberCreatedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Link-only consumer. Accounts and credentials are created only by
 * {@code InternalCredentialController}; this consumer resolves the canonical username,
 * defers with bounded retry when the account has not been provisioned yet, and then asks
 * the single auth-owned publisher to apply the idempotent {@code (memberId, userId)} link.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MemberCreatedStrategy implements KafkaEventStrategy<MemberCreatedEvent> {

    private static final int MAX_LINK_ATTEMPTS = 8;
    private static final long BASE_BACKOFF_MS = 50L;
    private static final long MAX_BACKOFF_MS = 500L;

    private final UserRepository userRepository;
    private final CanonicalUsernameResolver canonicalUsernameResolver;
    private final MemberLinkService memberLinkService;
    private final MemberEventIdempotencyService idempotencyService;

    @Override
    public void process(MemberCreatedEvent memberCreatedEvent) {
        String eventId = memberCreatedEvent.getEventId();
        if (!idempotencyService.shouldProcess(eventId)) {
            log.info("Ignoring already-processed member event {}", eventId);
            return;
        }

        String canonical = canonicalUsernameResolver.resolve(memberCreatedEvent.getUsername());
        User user = resolveWithBoundedRetry(canonical, eventId);
        if (user == null) {
            // The canonical username derives from telephone or email identity: it must never
            // reach the exception message or the log, only its truncated hash (HYG-US3-LEAK-007).
            throw new MemberLinkRetryExhaustedException(
                    "Account hash " + SensitiveLogRedactor.truncatedHash(canonical)
                            + " not provisioned for member event " + eventId);
        }

        // Never silently attach an existing account (for example an account-only super admin)
        // to a member because the phone/email happens to match. Only an account that auth
        // provisioned for this exact member may be auto-linked.
        if (user.getProvisionedMemberId() == null
                || !user.getProvisionedMemberId().equals(memberCreatedEvent.getMemberId())) {
            log.error("Refusing to auto-link account {} to member {}: account was not provisioned for this member",
                    user.getId(), memberCreatedEvent.getMemberId());
            return;
        }

        memberLinkService.link(memberCreatedEvent.getMemberId(), user.getId());
        // Separate local transaction only after the link operation succeeds.
        idempotencyService.markProcessed(eventId);
    }

    private User resolveWithBoundedRetry(String canonical, String eventId) {
        for (int attempt = 1; attempt <= MAX_LINK_ATTEMPTS; attempt++) {
            User user = userRepository.findByUsername(canonical).orElse(null);
            if (user != null) return user;
            if (attempt < MAX_LINK_ATTEMPTS) {
                // Exponential backoff, capped: provisioning is a separate network hop, so a
                // fixed ~500 ms window was too short for a slow first request.
                long backoff = Math.min(MAX_BACKOFF_MS, BASE_BACKOFF_MS << (attempt - 1));
                try {
                    Thread.sleep(backoff);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        log.error("Member event {} exhausted {} link attempts for canonical username hash {}",
                eventId, MAX_LINK_ATTEMPTS, SensitiveLogRedactor.truncatedHash(canonical));
        return null;
    }

    @Override
    public boolean supports(Class<?> clazz) {
        return MemberCreatedEvent.class.equals(clazz);
    }
}
