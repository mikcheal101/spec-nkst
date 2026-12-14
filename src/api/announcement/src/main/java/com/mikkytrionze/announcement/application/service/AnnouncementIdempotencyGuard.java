package com.mikkytrionze.announcement.application.service;

import com.mikkytrionze.announcement.api.response.AnnouncementResponse;
import com.mikkytrionze.announcement.domain.repository.AnnouncementRepository;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Guards duplicate announcement creates.
 *
 * <p>A retry carrying the same idempotency key returns the original response
 * without a second row. Simultaneous submissions with different keys rely on
 * the church-title unique constraint: the race loser surfaces a constraint
 * violation which is mapped to 409 Conflict.
 */
@Component
public class AnnouncementIdempotencyGuard {

    private final AnnouncementRepository repository;
    private final ConcurrentMap<String, AnnouncementResponse> seen = new ConcurrentHashMap<>();

    public AnnouncementIdempotencyGuard(AnnouncementRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    public AnnouncementResponse create(String key, Supplier<AnnouncementResponse> creator) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(creator, "creator");
        AnnouncementResponse cached = seen.get(key);
        if (cached != null && stillPresent(cached)) {
            return cached;
        }
        if (cached != null) {
            seen.remove(key, cached);
        }
        return seen.computeIfAbsent(key, current -> runCreator(creator));
    }

    private AnnouncementResponse runCreator(Supplier<AnnouncementResponse> creator) {
        try {
            return creator.get();
        } catch (DataIntegrityViolationException duplicate) {
            throw conflict(duplicate);
        } catch (RuntimeException failure) {
            if (isDuplicate(failure)) {
                throw conflict(failure);
            }
            throw failure;
        }
    }

    private boolean stillPresent(AnnouncementResponse cached) {
        return cached.getId() != null && repository.existsById(cached.getId());
    }

    private boolean isDuplicate(RuntimeException failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof DataIntegrityViolationException
                    || cause instanceof ConstraintViolationException
                    || cause instanceof SQLIntegrityConstraintViolationException) {
                return true;
            }
        }
        return false;
    }

    private ResponseStatusException conflict(RuntimeException cause) {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Announcement already exists", cause);
    }
}
