package com.mikkytrionze.churchmanagement.member.application.service;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * T006 (026-member-verification-review, FR-009): durable idempotency-key store for review
 * actions, backed by {@code member_verification_review_keys} (T007).
 *
 * <p>Complements the audit-table replay in {@link MemberVerificationService}: the audit row
 * rebuilds the byte-identical response body, while this store is the global first-use
 * registry — one key yields one outcome. A repeat carrying a recorded key for the same
 * outcome resolves to the stored result; a second transition never occurs.
 *
 * <p>Degraded environments: when the table is absent (entity-only {@code create-drop}
 * integration schemas, or a node running ahead of the T007 migration), reads resolve to
 * empty and writes are skipped with a warning, so the audit-table guard keeps enforcing
 * one-outcome-per-key. Any other persistence failure propagates fail-closed.
 */
@Slf4j
public class MemberVerificationReviewIdempotencySupport {

    private static final String SELECT_OUTCOME_SQL = "SELECT outcome"
            + " FROM member_verification_review_keys WHERE idempotency_key = ?";
    private static final String INSERT_SQL = "INSERT INTO member_verification_review_keys"
            + " (church_id, member_id, reviewer_id, idempotency_key, outcome, created_at)"
            + " VALUES (?, ?, ?, ?, ?, ?)";

    private final JdbcTemplate jdbcTemplate;

    public MemberVerificationReviewIdempotencySupport(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Returns the outcome already recorded for the key, or empty when the key is blank,
     * unrecorded, or the store table is absent in this environment.
     *
     * <p>Reads via {@code query} (not the audit path {@code queryForList}) so the two
     * stores keep independent contracts.
     *
     * @param idempotencyKey client-supplied key, may be blank
     * @return the stored outcome, or empty
     */
    public Optional<String> findOutcome(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return Optional.empty();
        }
        try {
            String outcome = jdbcTemplate.query(SELECT_OUTCOME_SQL,
                    result -> result.next() ? result.getString(1) : null,
                    idempotencyKey);
            if (outcome == null) {
                return Optional.empty();
            }
            return Optional.of(outcome);
        } catch (BadSqlGrammarException missingTable) {
            log.debug("Review idempotency store unavailable; treating key as unrecorded");
            return Optional.empty();
        }
    }

    /**
     * Reports whether the key was already recorded for the given outcome. Never touches
     * the database for a blank key.
     *
     * @param idempotencyKey client-supplied key, may be blank
     * @param outcome expected recorded outcome
     * @return true only when the stored outcome matches
     */
    public boolean isOutcome(String idempotencyKey, String outcome) {
        return findOutcome(idempotencyKey).filter(outcome::equals).isPresent();
    }

    /**
     * Records the first use of a key. A conflicting insert for an already-recorded key
     * keeps the original row (first writer wins); a conflict with no stored row is
     * rethrown. Blank keys are ignored.
     *
     * @param churchId scope of the review action
     * @param memberId subject member
     * @param reviewerId acting reviewer, may be null
     * @param idempotencyKey client-supplied key, may be blank
     * @param outcome outcome to record
     */
    public void record(Long churchId, Long memberId, Long reviewerId,
            String idempotencyKey, String outcome) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return;
        }
        try {
            jdbcTemplate.update(INSERT_SQL, churchId, memberId, reviewerId, idempotencyKey,
                    outcome, Timestamp.valueOf(LocalDateTime.now()));
        } catch (DataIntegrityViolationException conflict) {
            if (findOutcome(idempotencyKey).isPresent()) {
                log.debug("Review idempotency key already recorded; keeping first outcome");
                return;
            }
            throw conflict;
        } catch (BadSqlGrammarException missingTable) {
            log.warn("Review idempotency store unavailable; key not recorded");
        }
    }
}
