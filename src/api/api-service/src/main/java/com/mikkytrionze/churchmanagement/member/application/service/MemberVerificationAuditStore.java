package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.AuditDuplicateReplayException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationAuditWriteFailedException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationConflictException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;

/**
 * Audit-ledger writes for the verification transitions.
 *
 * <p>Each successful change writes exactly one row; the idempotency unique
 * key arbitrates concurrent first-writes for one key and the loser replays
 * the stored result instead of leaking a conflict.
 */
public class MemberVerificationAuditStore {

    private static final String STATUS_CHANGE = "STATUS_CHANGE";
    private static final String OUTCOME_SUCCESS = "SUCCESS";
    private static final String OUTCOME_FAILED = "FAILED";

    private final JdbcTemplate jdbcTemplate;
    private final MemberVerificationReviewIdempotencySupport reviewKeys;
    private final MemberVerificationReplay replay;

    public MemberVerificationAuditStore(JdbcTemplate jdbcTemplate,
            MemberVerificationReviewIdempotencySupport reviewKeys,
            MemberVerificationReplay replay) {
        this.jdbcTemplate = jdbcTemplate;
        this.reviewKeys = reviewKeys;
        this.replay = replay;
    }

    public MemberVerificationReviewIdempotencySupport reviewKeys() {
        return reviewKeys;
    }

    public long insertAuditGuarded(Long actorId, Long subjectMemberId, Long churchId,
            String priorStatus, String newStatus, String reasonText, String idempotencyKey,
            LocalDateTime eventAt) {
        try {
            try {
                return insertAudit(actorId, subjectMemberId, churchId, priorStatus, newStatus,
                        reasonText, idempotencyKey, eventAt);
            } catch (DataIntegrityViolationException duplicate) {
                Map<String, Object> raced = replay.findReplay(subjectMemberId, newStatus,
                        idempotencyKey);
                if (raced != null) {
                    throw new AuditDuplicateReplayException(raced);
                }
                throw duplicate;
            }
        } catch (AuditDuplicateReplayException raced) {
            throw raced;
        } catch (RuntimeException auditFailed) {
            throw new VerificationAuditWriteFailedException(auditFailed);
        }
    }

    private long insertAudit(Long actorId, Long subjectMemberId, Long churchId,
            String priorStatus, String newStatus, String reasonText, String idempotencyKey,
            LocalDateTime eventAt) {
        KeyHolder keys = new GeneratedKeyHolder();
        String key = (idempotencyKey == null || idempotencyKey.isBlank()) ? null : idempotencyKey;
        jdbcTemplate.update(connection -> auditStatement(connection, actorId, subjectMemberId,
                churchId, STATUS_CHANGE, priorStatus, newStatus, OUTCOME_SUCCESS, reasonText,
                key, eventAt), keys);
        Number generated = keys.getKey();
        if (generated == null) {
            throw new IllegalStateException("Audit insert did not generate an event id");
        }
        return generated.longValue();
    }

    public long insertConflictAudit(Long actorId, Long subjectMemberId, Long churchId,
            String priorStatus, String requestedStatus, Integer currentVersion,
            int expectedVersion, String idempotencyKey, LocalDateTime eventAt) {
        try {
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("reasons", List.of());
            detail.put("correctionSteps", List.of());
            Map<String, Object> conflict = new LinkedHashMap<>();
            conflict.put("expectedVersion", expectedVersion);
            conflict.put("currentVersion", currentVersion);
            conflict.put("resolution", "conflict");
            detail.put("conflict", conflict);
            MemberVerificationJson.putAuditContext(detail, churchId);
            KeyHolder keys = new GeneratedKeyHolder();
            String reasonText = MemberVerificationJson.toDetailJson(detail);
            jdbcTemplate.update(connection -> auditStatement(connection, actorId,
                    subjectMemberId, churchId, STATUS_CHANGE, priorStatus, requestedStatus,
                    OUTCOME_FAILED, reasonText, idempotencyKey, eventAt), keys);
            Number generated = keys.getKey();
            if (generated == null) {
                throw new IllegalStateException("Conflict audit did not generate an event id");
            }
            return generated.longValue();
        } catch (DataIntegrityViolationException duplicate) {
            throw new VerificationConflictException(priorStatus, requestedStatus,
                    currentVersion, expectedVersion);
        } catch (RuntimeException auditFailed) {
            throw new VerificationAuditWriteFailedException(auditFailed);
        }
    }

    private PreparedStatement auditStatement(Connection connection, Long actorId,
            Long subjectMemberId, Long churchId, String eventType, String priorStatus,
            String newStatus, String outcome, String reasonText, String idempotencyKey,
            LocalDateTime eventAt)
            throws java.sql.SQLException {
        PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO member_audit_events (event_type, actor_id, subject_member_id,"
                        + " church_id, prior_status, new_status, outcome, reason_text,"
                        + " idempotency_key, event_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS);
        statement.setString(1, eventType);
        setNullableLong(statement, 2, actorId);
        statement.setLong(3, subjectMemberId);
        setNullableLong(statement, 4, churchId);
        statement.setString(5, priorStatus);
        statement.setString(6, newStatus);
        statement.setString(7, outcome);
        statement.setString(8, reasonText);
        statement.setString(9, idempotencyKey);
        statement.setTimestamp(10, Timestamp.valueOf(eventAt));
        return statement;
    }

    private static void setNullableLong(PreparedStatement statement, int index, Long value)
            throws java.sql.SQLException {
        if (value == null) {
            statement.setNull(index, java.sql.Types.BIGINT);
        } else {
            statement.setLong(index, value);
        }
    }
}
