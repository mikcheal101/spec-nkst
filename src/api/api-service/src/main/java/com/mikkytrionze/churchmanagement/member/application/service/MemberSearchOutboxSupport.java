package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;

import java.util.function.Supplier;

import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** After-commit outbox dispatch plus search-index enqueue helpers. */
@Slf4j
public class MemberSearchOutboxSupport {

    private final MemberEventOutbox memberEventOutbox;
    private final Supplier<com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService> searchOutbox;

    public MemberSearchOutboxSupport(MemberEventOutbox memberEventOutbox,
            Supplier<com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService> searchOutbox) {
        this.memberEventOutbox = memberEventOutbox;
        this.searchOutbox = searchOutbox;
    }

    void dispatchAfterCommit(Long outboxId) {
        if (outboxId == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatchNow(outboxId);
                }
            });
        } else {
            dispatchNow(outboxId);
        }
    }

    private void dispatchNow(Long outboxId) {
        try {
            memberEventOutbox.dispatch(outboxId);
        } catch (RuntimeException brokerFailure) {
            log.warn("Member outbox dispatch deferred for event {}: {}",
                    outboxId, brokerFailure.getMessage());
        }
    }

    void enqueueUpsert(Member member) {
        var service = searchOutbox.get();
        if (service != null) {
            service.enqueueUpsert(
                    com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType.MEMBER,
                    member.getId(), memberVersion(member),
                    org.slf4j.MDC.get("correlationId"));
        }
    }

    void enqueueDelete(Member member) {
        var service = searchOutbox.get();
        if (service != null) {
            service.enqueueDelete(
                    com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType.MEMBER,
                    member.getId(), memberVersion(member),
                    org.slf4j.MDC.get("correlationId"));
        }
    }

    private long memberVersion(Member member) {
        java.time.LocalDateTime timestamp = member.getUpdatedAt() != null
                ? member.getUpdatedAt()
                : member.getCreatedAt();
        return timestamp == null
                ? System.currentTimeMillis()
                : timestamp.toInstant(java.time.ZoneOffset.UTC).toEpochMilli();
    }
}
