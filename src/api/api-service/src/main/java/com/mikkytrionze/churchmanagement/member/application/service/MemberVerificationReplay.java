package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Idempotent-replay reads for the verification transitions.
 *
 * <p>A repeat carrying a recorded key returns the stored result instead of
 * performing a second transition; replays read only {@code SUCCESS} rows so
 * conflict-ledger rows never resolve as decisions.
 */
public class MemberVerificationReplay {

    private static final String STATUS_CHANGE = "STATUS_CHANGE";
    private static final String OUTCOME_SUCCESS = "SUCCESS";

    private final JdbcTemplate jdbcTemplate;
    private final MemberVerificationReviewIdempotencySupport reviewKeys;
    private final MemberVerificationStatusRepository statusRepository;

    public MemberVerificationReplay(JdbcTemplate jdbcTemplate,
            MemberVerificationReviewIdempotencySupport reviewKeys,
            MemberVerificationStatusRepository statusRepository) {
        this.jdbcTemplate = jdbcTemplate;
        this.reviewKeys = reviewKeys;
        this.statusRepository = statusRepository;
    }

    public Map<String, Object> replayIfCurrent(Long memberId, String target,
            String key, String current) {
        if (!target.equals(current)) {
            return null;
        }
        if (reviewKeys.isOutcome(key, target)) {
            Map<String, Object> stored = findReplay(memberId, target, key);
            if (stored != null) {
                return stampReviewVersion(stored, currentRow(memberId).orElse(null));
            }
        }
        Map<String, Object> replay = findReplay(memberId, target, key);
        if (replay != null) {
            return stampReviewVersion(replay, currentRow(memberId).orElse(null));
        }
        return null;
    }

    public Map<String, Object> findReplay(Long subjectMemberId, String targetStatus,
            String idempotencyKey) {
        Map<String, Object> stored = findReplayRow(subjectMemberId, targetStatus,
                idempotencyKey);
        if (stored == null) {
            return null;
        }
        String prior = (String) stored.get("prior_status");
        String next = (String) stored.get("new_status");
        String at = MemberVerificationJson.toTimestampString(stored.get("event_at"));
        Map<String, String> detail = MemberVerificationJson.parseEnvelope(
                (String) stored.get("reason_text"));
        return buildReplayResult(stored, prior, next, at, detail);
    }

    private Map<String, Object> buildReplayResult(Map<String, Object> stored,
            String prior, String next, String at, Map<String, String> detail) {
        Long subject = MemberVerificationJson.toLong(stored.get("subject_member_id"));
        Long churchId = MemberVerificationJson.toLong(stored.get("church_id"));
        Long actorId = MemberVerificationJson.toLong(stored.get("actor_id"));
        List<String> reasons = MemberVerificationJson.parseJsonStringList(detail.get("reasons"));
        List<String> steps = MemberVerificationJson.parseJsonStringList(
                detail.get("correctionSteps"));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("memberId", subject);
        result.put("churchId", churchId);
        result.put("priorStatus", prior);
        result.put("newStatus", next);
        if (MemberVerificationStatus.REJECTED.equals(next)) {
            result.put("reasons", reasons);
            result.put("correctionSteps", steps);
            result.put("actor", actorId);
            result.put("effectiveTime", at);
        } else if (MemberVerificationStatus.PENDING_VERIFICATION.equals(next)) {
            result.put("submitTime", at);
            result.put("profileId", MemberVerificationJson.parseProfileId(
                    detail.get("profileId")));
        } else {
            result.put("actor", actorId);
            result.put("effectiveTime", at);
            String note = detail.get("note");
            if (note != null && !note.isBlank()) {
                result.put("note", note);
            }
        }
        return result;
    }

    private Map<String, Object> findReplayRow(Long subjectMemberId, String targetStatus,
            String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return null;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT actor_id, subject_member_id, church_id, prior_status, new_status,"
                        + " reason_text, event_at FROM member_audit_events"
                        + " WHERE subject_member_id = ? AND event_type = ? AND outcome = ?"
                        + " AND new_status = ? AND idempotency_key = ? ORDER BY id DESC LIMIT 1",
                subjectMemberId, STATUS_CHANGE, OUTCOME_SUCCESS, targetStatus, idempotencyKey);
        if (rows.isEmpty()) {
            return null;
        }
        return rows.get(0);
    }

    public Map<String, Object> stampReviewVersion(Map<String, Object> result,
            MemberVerificationStatus row) {
        result.put("version", row == null ? null : row.getVersion());
        return result;
    }

    public Integer currentVersionOf(Long memberId) {
        return currentRow(memberId).map(MemberVerificationStatus::getVersion)
                .orElse(null);
    }

    public Map<String, Object> resubmitReplayView(Map<String, Object> replay,
            Integer version) {
        Map<String, Object> view = new LinkedHashMap<>(replay);
        view.put("state", MemberVerificationStatus.PENDING_VERIFICATION);
        view.put("version", version);
        return view;
    }

    public Map<String, Object> findReviewResubmitReplay(Long memberId, String key,
            String current) {
        if (reviewKeys.isOutcome(key, MemberVerificationStatus.PENDING_VERIFICATION)
                && MemberVerificationStatus.PENDING_VERIFICATION.equals(current)) {
            Map<String, Object> stored = findReplay(memberId,
                    MemberVerificationStatus.PENDING_VERIFICATION, key);
            if (stored != null) {
                return resubmitReplayView(stored, currentVersionOf(memberId));
            }
        }
        Map<String, Object> found = findReplay(memberId,
                MemberVerificationStatus.PENDING_VERIFICATION, key);
        if (found != null && MemberVerificationStatus.PENDING_VERIFICATION.equals(current)) {
            return resubmitReplayView(found, currentVersionOf(memberId));
        }
        return null;
    }

    private Optional<MemberVerificationStatus> currentRow(Long memberId) {
        if (memberId == null) {
            return Optional.empty();
        }
        return statusRepository.findById(memberId);
    }
}
