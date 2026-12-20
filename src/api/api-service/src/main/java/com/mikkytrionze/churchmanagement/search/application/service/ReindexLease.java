package com.mikkytrionze.churchmanagement.search.application.service;

import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * T012 - advisory reindex lease. Prefers the MySQL named lock so replicas cannot reindex
 * concurrently, and falls back to a per-instance lock when no database is available.
 */
@Slf4j
public class ReindexLease {

    private static final String ADVISORY_LOCK = "nkst_search_reindex";

    private final ObjectProvider<JdbcTemplate> jdbcProvider;
    private final AtomicBoolean advisoryLocked = new AtomicBoolean(false);

    public ReindexLease(ObjectProvider<JdbcTemplate> jdbcProvider) {
        this.jdbcProvider = jdbcProvider;
    }

    public boolean acquire(AtomicBoolean running) {
        JdbcTemplate jdbc = jdbc();
        if (jdbc == null) {
            return running.compareAndSet(false, true);
        }
        try {
            Integer acquired = jdbc.queryForObject("SELECT GET_LOCK(?, 0)", Integer.class, ADVISORY_LOCK);
            if (acquired != null && acquired == 1) {
                running.set(true);
                advisoryLocked.set(true);
                return true;
            }
            return false;
        } catch (RuntimeException exception) {
            log.warn("Database reindex lease unavailable; falling back to the per-instance lock: {}",
                    exception.getMessage());
            return running.compareAndSet(false, true);
        }
    }

    public void release(AtomicBoolean running) {
        running.set(false);
        if (!advisoryLocked.getAndSet(false)) {
            return;
        }
        JdbcTemplate jdbc = jdbc();
        if (jdbc == null) {
            return;
        }
        try {
            jdbc.queryForObject("SELECT RELEASE_LOCK(?)", Integer.class, ADVISORY_LOCK);
        } catch (RuntimeException exception) {
            log.warn("Failed to release the reindex lease: {}", exception.getMessage());
        }
    }

    private JdbcTemplate jdbc() {
        return jdbcProvider == null ? null : jdbcProvider.getIfAvailable();
    }
}
