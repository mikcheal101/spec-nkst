package com.mikkytrionze.auth.common.application.service;

import com.mikkytrionze.auth.common.domain.model.MemberProcessedEvent;
import com.mikkytrionze.auth.common.domain.repository.MemberProcessedEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Dedup for consumed member-created events. The marker is written in its own transaction so
 * it never shares a boundary with the cross-service link call.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberEventIdempotencyService {

    private final MemberProcessedEventRepository repository;

    public boolean shouldProcess(String eventId) {
        if (eventId == null || eventId.isBlank()) return true;
        return !repository.existsById(eventId);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markProcessed(String eventId) {
        if (eventId == null || eventId.isBlank()) return;
        if (repository.existsById(eventId)) return;
        try {
            repository.saveAndFlush(MemberProcessedEvent.builder()
                    .eventId(eventId)
                    .processedAt(Instant.now())
                    .build());
        } catch (DataIntegrityViolationException alreadyProcessed) {
            log.debug("Member event {} was already marked processed", eventId);
        }
    }
}
