package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.AuditDuplicateReplayException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationTransitionException;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Admin-only revoke returning a verified member to pending for re-review.
 *
 * <p>The pending flip and the tier deny commit in the same transaction; a
 * same-key repeat after success replays the stored {@code SUCCESS} result
 * byte-identical (current version stamped) with no second audit row. First
 * writer wins; unknown keys on a non-verified member still fail closed as
 * invalid transitions.
 */
public class MemberVerificationRevokeService {

    private final SecurityUtils securityUtils;
    private final MemberVerificationReviewIdempotencySupport reviewKeys;
    private final MemberVerificationReviewGuards guards;
    private final MemberVerificationAuditStore audits;
    private final MemberVerificationReplay replay;
    private final MemberVerificationStatusStore store;
    private final JdbcTemplate jdbcTemplate;

    public MemberVerificationRevokeService(MemberRepository memberRepository,
            MemberVerificationStatusRepository statusRepository,
            SecurityUtils securityUtils, JdbcTemplate jdbcTemplate,
            MemberVerificationReviewIdempotencySupport reviewKeys) {
        this.securityUtils = securityUtils;
        this.reviewKeys = reviewKeys;
        this.guards = new MemberVerificationReviewGuards(memberRepository, statusRepository,
                securityUtils);
        MemberVerificationReplay replay = new MemberVerificationReplay(jdbcTemplate,
                reviewKeys, statusRepository);
        this.replay = replay;
        this.audits = new MemberVerificationAuditStore(jdbcTemplate, reviewKeys, replay);
        this.store = new MemberVerificationStatusStore(memberRepository, statusRepository);
        this.jdbcTemplate = jdbcTemplate;
    }

    public Map<String, Object> revoke(Long memberId, Long churchId,
            Integer expectedVersion, String reason, String idempotencyKey) {
        String key = guards.requireReviewKey(idempotencyKey);
        int expected = guards.requireReviewVersion(expectedVersion);
        guards.requireRevokeScope(memberId, churchId);
        String current = store.currentStatusOf(memberId);
        Map<String, Object> replayed = findRevokeReplay(memberId, key, current);
        if (replayed != null) {
            return replayed;
        }
        guards.requireVerifiedForRevoke(memberId, current, expected);
        String cleanReason = guards.requireRevokeReason(reason);
        LocalDateTime now = MemberVerificationJson.effectiveNow();
        Long actorId = securityUtils.getCurrentUserIdOrNull();
        Long auditId = insertRevokeAudit(actorId, memberId, churchId, current, cleanReason, key, now);
        if (auditId == null) {
            Map<String, Object> raced = buildRevokeReplay(memberId, key);
            if (raced != null) {
                return raced;
            }
            throw new VerificationTransitionException(store.currentStatusOf(memberId),
                    MemberVerificationStatus.PENDING_VERIFICATION);
        }
        MemberVerificationStatus saved =
                store.flipToPendingForRevoke(memberId, actorId, auditId, now);
        store.syncGatingTier(memberId, MemberVerificationStatus.PENDING_VERIFICATION);
        reviewKeys.record(churchId, memberId, actorId, key,
                MemberVerificationStatus.PENDING_VERIFICATION);
        return revokeResult(memberId, churchId, current, actorId, now, cleanReason,
                saved.getVersion());
    }

    private Long insertRevokeAudit(Long actorId, Long memberId, Long churchId, String current,
            String cleanReason, String key, LocalDateTime now) {
        try {
            return audits.insertAuditGuarded(actorId, memberId, churchId, current,
                    MemberVerificationStatus.PENDING_VERIFICATION,
                    MemberVerificationJson.envelope(List.of(cleanReason), List.of(), null,
                            null, churchId),
                    key, now);
        } catch (AuditDuplicateReplayException duplicate) {
            return null;
        }
    }

    private Map<String, Object> findRevokeReplay(Long memberId, String key,
            String current) {
        if (!MemberVerificationStatus.PENDING_VERIFICATION.equals(current)) {
            return null;
        }
        if (reviewKeys.isOutcome(key, MemberVerificationStatus.PENDING_VERIFICATION)) {
            Map<String, Object> stored = buildRevokeReplay(memberId, key);
            if (stored != null) {
                return stored;
            }
        }
        return buildRevokeReplay(memberId, key);
    }

    private Map<String, Object> buildRevokeReplay(Long memberId, String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT actor_id, subject_member_id, church_id, prior_status, new_status,"
                        + " reason_text, event_at FROM member_audit_events"
                        + " WHERE subject_member_id = ? AND event_type = ? AND outcome = ?"
                        + " AND new_status = ? AND idempotency_key = ? ORDER BY id DESC LIMIT 1",
                memberId, "STATUS_CHANGE", "SUCCESS",
                MemberVerificationStatus.PENDING_VERIFICATION, key);
        if (rows.isEmpty()) {
            return null;
        }
        return replayResult(rows.get(0), memberId);
    }

    private Map<String, Object> replayResult(Map<String, Object> stored, Long memberId) {
        Long subject = MemberVerificationJson.toLong(stored.get("subject_member_id"));
        Long scopedChurch = MemberVerificationJson.toLong(stored.get("church_id"));
        Long actorId = MemberVerificationJson.toLong(stored.get("actor_id"));
        String prior = (String) stored.get("prior_status");
        String next = (String) stored.get("new_status");
        String at = MemberVerificationJson.toTimestampString(stored.get("event_at"));
        Map<String, String> detail = MemberVerificationJson.parseEnvelope(
                (String) stored.get("reason_text"));
        List<String> reasons = MemberVerificationJson.parseJsonStringList(
                detail.get("reasons"));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("memberId", subject);
        result.put("churchId", scopedChurch);
        result.put("priorStatus", prior);
        result.put("newStatus", next);
        result.put("actor", actorId);
        result.put("effectiveTime", at);
        result.put("reason", reasons.isEmpty() ? null : reasons.get(0));
        return replay.stampReviewVersion(result,
                store.currentRowOf(memberId).orElse(null));
    }

    private Map<String, Object> revokeResult(Long memberId, Long churchId,
            String priorStatus, Long actorId, LocalDateTime effectiveTime,
            String reason, Integer version) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("memberId", memberId);
        result.put("churchId", churchId);
        result.put("priorStatus", priorStatus);
        result.put("newStatus", MemberVerificationStatus.PENDING_VERIFICATION);
        result.put("actor", actorId);
        result.put("effectiveTime", effectiveTime.toString());
        result.put("reason", reason);
        result.put("version", version);
        return result;
    }
}
