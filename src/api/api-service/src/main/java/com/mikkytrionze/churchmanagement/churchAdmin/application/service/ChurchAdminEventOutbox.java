package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import com.mikkytrionze.churchAdmin.application.dto.ChurchAdminUpdatedEvent;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.gateway.ChurchAdminEventPublisher;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.ChurchAdminOutboxEvent;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.ChurchAdminOutboxRepository;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional outbox for church-admin role events. Enqueue is part of the caller's
 * transaction, so an outbox failure fails the mutation. Dispatch runs after commit and
 * records failures on the row instead of silently dropping the event.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChurchAdminEventOutbox {

    static final int MAX_ATTEMPTS = 5;

    private final ChurchAdminOutboxRepository outboxRepository;
    private final ChurchAdminEventPublisher eventPublisher;

    public Long enqueueChurchAdminUpdated(boolean activate, Long churchId, Long memberId) {
        if (memberId == null) {
            throw new IllegalArgumentException("Role event requires a member id");
        }
        ChurchAdminOutboxEvent event = ChurchAdminOutboxEvent.builder()
                .eventType("CHURCH_ADMIN_UPDATED")
                .churchId(churchId)
                .memberId(memberId)
                .activate(activate)
                .status(ChurchAdminOutboxEvent.Status.PENDING)
                .attempts(0)
                .createdAt(Instant.now())
                .build();
        ChurchAdminOutboxEvent saved = outboxRepository.saveAndFlush(event);
        if (saved == null || saved.getId() == null) {
            throw new IllegalStateException("Role event outbox did not persist an id");
        }
        return saved.getId();
    }

    public void dispatch(Long eventId) {
        if (eventId == null) return;
        ChurchAdminOutboxEvent event = outboxRepository.findById(eventId).orElse(null);
        if (event == null || event.getStatus() != ChurchAdminOutboxEvent.Status.PENDING) return;
        dispatchInternal(event);
    }

    @Transactional
    public int dispatchPending() {
        List<ChurchAdminOutboxEvent> pending = outboxRepository
                .findByStatusAndAttemptsLessThan(ChurchAdminOutboxEvent.Status.PENDING, MAX_ATTEMPTS);
        pending.forEach(this::dispatchInternal);
        return pending.size();
    }

    private void dispatchInternal(ChurchAdminOutboxEvent event) {
        try {
            eventPublisher.publishChurchAdminUpdated(ChurchAdminUpdatedEvent.builder()
                    .activate(Boolean.TRUE.equals(event.getActivate()))
                    .churchId(event.getChurchId())
                    .memberId(event.getMemberId())
                    .build());
            event.setStatus(ChurchAdminOutboxEvent.Status.SENT);
            event.setSentAt(Instant.now());
            event.setLastError(null);
        } catch (RuntimeException ex) {
            event.setAttempts((event.getAttempts() == null ? 0 : event.getAttempts()) + 1);
            event.setLastError(trimError(ex));
            log.warn("Church admin outbox event {} remains pending after dispatch failure: {}",
                    event.getId(), event.getLastError());
        }
        outboxRepository.save(event);
    }

    private String trimError(RuntimeException ex) {
        String message = ex.getMessage() == null || ex.getMessage().isBlank()
                ? ex.getClass().getSimpleName()
                : ex.getMessage();
        return message.length() > 512 ? message.substring(0, 512) : message;
    }
}
