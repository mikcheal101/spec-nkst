package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Claims PENDING/stale-IN_PROGRESS outbox rows whose after-commit publish attempt failed. */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChurchAdminOutboxDispatcher {

    private final ChurchAdminEventOutbox outbox;

    @Scheduled(fixedDelayString = "${church-admin.outbox.dispatch-delay-ms:30000}")
    public void dispatchPending() {
        int retried = outbox.dispatchPending();
        if (retried > 0) {
            log.info("Retried {} pending church-admin outbox event(s)", retried);
        }
    }
}
