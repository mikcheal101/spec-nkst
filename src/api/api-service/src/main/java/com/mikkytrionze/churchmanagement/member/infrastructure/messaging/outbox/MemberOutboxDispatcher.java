package com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Retries PENDING/stale-IN_PROGRESS rows whose after-commit publish failed. */
@Slf4j
@Component
@RequiredArgsConstructor
public class MemberOutboxDispatcher {

    private final MemberEventOutbox outbox;

    @Scheduled(fixedDelayString = "${members.outbox.dispatch-delay-ms:30000}")
    public void dispatchPending() {
        int retried = outbox.dispatchPending();
        if (retried > 0) {
            log.info("Retried {} pending member outbox event(s)", retried);
        }
    }
}
