package com.mikkytrionze.auth.common.application.service;

import com.mikkytrionze.auth.common.domain.model.ChurchAdminProcessedEvent;
import com.mikkytrionze.auth.common.domain.repository.ChurchAdminProcessedEventRepository;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kafka delivers church-admin role events at least once. The outbox event id is
 * persisted as a durable marker so a replay can be skipped after the role mutation
 * has been applied. Legacy events without an id are always processed because the
 * role update itself is set-like.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChurchAdminEventIdempotencyService {

    private final ChurchAdminProcessedEventRepository repository;

    public Boolean shouldProcess(String eventId) {
        if (eventId == null || eventId.isBlank()) {
            return Boolean.TRUE;
        }
        return !repository.existsById(eventId);
    }

    @Transactional
    public void markProcessed(String eventId) {
        if (eventId == null || eventId.isBlank()) {
            return;
        }
        if (repository.existsById(eventId)) {
            return;
        }
        try {
            repository.saveAndFlush(ChurchAdminProcessedEvent.builder()
                    .eventId(eventId)
                    .processedAt(Instant.now())
                    .build());
        } catch (DataIntegrityViolationException ex) {
            // Another consumer recorded the same event first; that is the desired outcome.
            log.debug("Church admin event {} was already marked processed", eventId);
        }
    }
}
