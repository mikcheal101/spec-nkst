package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.AuditDuplicateReplayException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationConflictException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationValidationException;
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
 * Versioned church-scoped review decisions with optimistic locking.
 *
 * <p>The expected version must match storage; a repeat of a recorded key
 * returns the stored outcome with no second transition, and a stale write
 * records one conflict row before failing.
 */
public class MemberVerificationDecisionService {

    private final SecurityUtils securityUtils;
    private final MemberVerificationReviewIdempotencySupport reviewKeys;
    private final MemberVerificationReviewGuards guards;
    private final MemberVerificationAuditStore audits;
    private final MemberVerificationReplay replay;
    private final MemberVerificationStatusStore store;

    public MemberVerificationDecisionService(MemberRepository memberRepository,
            MemberVerificationStatusRepository statusRepository,
            SecurityUtils securityUtils, JdbcTemplate jdbcTemplate,
            MemberVerificationReviewIdempotencySupport reviewKeys) {
        this.securityUtils = securityUtils;
        this.reviewKeys = reviewKeys;
        this.guards = new MemberVerificationReviewGuards(memberRepository, statusRepository,
                securityUtils);
        this.replay = new MemberVerificationReplay(jdbcTemplate, reviewKeys, statusRepository);
        this.audits = new MemberVerificationAuditStore(jdbcTemplate, reviewKeys, replay);
        this.store = new MemberVerificationStatusStore(memberRepository, statusRepository);
    }

    public Map<String, Object> approve(Long memberId, Long churchId,
            Integer expectedVersion, String note, String idempotencyKey) {
        String key = guards.requireReviewKey(idempotencyKey);
        int expected = guards.requireReviewVersion(expectedVersion);
        guards.requireReviewScope(memberId, churchId);
        String current = store.currentStatusOf(memberId);
        Map<String, Object> found = replay.replayIfCurrent(memberId,
                MemberVerificationStatus.VERIFIED, key, current);
        if (found != null) {
            return found;
        }
        Long actorId = securityUtils.getCurrentUserIdOrNull();
        checkReviewVersion(memberId, churchId, actorId,
                MemberVerificationStatus.VERIFIED, expected, key);
        guards.requirePendingForDecision(current, MemberVerificationStatus.VERIFIED);
        LocalDateTime now = MemberVerificationJson.effectiveNow();
        final long auditId;
        try {
            auditId = audits.insertAuditGuarded(actorId, memberId, churchId, current,
                    MemberVerificationStatus.VERIFIED, MemberVerificationJson.envelope(
                            List.of(), List.of(), note, null, churchId), key, now);
        } catch (AuditDuplicateReplayException raced) {
            return replay.stampReviewVersion(raced.getReplay(),
                    store.currentRowOf(memberId).orElse(null));
        }
        store.upsertStatus(memberId, MemberVerificationStatus.VERIFIED, actorId, List.of(),
                List.of(), auditId, now);
        reviewKeys.record(churchId, memberId, actorId, key,
                MemberVerificationStatus.VERIFIED);
        return approveResult(memberId, churchId, current, actorId, now, note,
                replay.currentVersionOf(memberId));
    }

    public Map<String, Object> reject(Long memberId, Long churchId,
            Integer expectedVersion, List<String> reasons,
            List<String> correctionSteps, String idempotencyKey) {
        String key = guards.requireReviewKey(idempotencyKey);
        int expected = guards.requireReviewVersion(expectedVersion);
        guards.requireReviewScope(memberId, churchId);
        String current = store.currentStatusOf(memberId);
        Map<String, Object> found = replay.replayIfCurrent(memberId,
                MemberVerificationStatus.REJECTED, key, current);
        if (found != null) {
            return found;
        }
        Long actorId = securityUtils.getCurrentUserIdOrNull();
        checkReviewVersion(memberId, churchId, actorId,
                MemberVerificationStatus.REJECTED, expected, key);
        guards.requirePendingForDecision(current, MemberVerificationStatus.REJECTED);
        List<String> cleanReasons = cleanDecisionReasons(reasons);
        List<String> cleanSteps = MemberVerificationJson.cleanTextList(correctionSteps);
        LocalDateTime now = MemberVerificationJson.effectiveNow();
        final long auditId;
        try {
            auditId = audits.insertAuditGuarded(actorId, memberId, churchId, current,
                    MemberVerificationStatus.REJECTED, MemberVerificationJson.envelope(
                            cleanReasons, cleanSteps, null, null, churchId), key, now);
        } catch (AuditDuplicateReplayException raced) {
            return replay.stampReviewVersion(raced.getReplay(),
                    store.currentRowOf(memberId).orElse(null));
        }
        store.upsertStatus(memberId, MemberVerificationStatus.REJECTED, actorId, cleanReasons,
                cleanSteps, auditId, now);
        reviewKeys.record(churchId, memberId, actorId, key,
                MemberVerificationStatus.REJECTED);
        return rejectResult(memberId, churchId, current, actorId, now, cleanReasons,
                cleanSteps, replay.currentVersionOf(memberId));
    }

    private void checkReviewVersion(Long memberId, Long churchId, Long actorId,
            String requestedStatus, int expected, String key) {
        MemberVerificationStatus row = store.currentRowOf(memberId).orElse(null);
        String current = store.currentStatusOf(memberId);
        if (row == null) {
            throw new MemberVerificationExceptions.VerificationTransitionException(current,
                    requestedStatus);
        }
        if (row.getVersion() != null && row.getVersion() == expected) {
            return;
        }
        audits.insertConflictAudit(actorId, memberId, churchId, current, requestedStatus,
                row.getVersion(), expected, key, MemberVerificationJson.effectiveNow());
        throw new VerificationConflictException(current, requestedStatus,
                row.getVersion(), expected);
    }

    private List<String> cleanDecisionReasons(List<String> reasons) {
        List<String> cleaned = MemberVerificationJson.cleanTextList(reasons);
        if (cleaned.isEmpty()) {
            throw new VerificationValidationException(
                    Map.of("reasons", "at least one rejection reason is required"));
        }
        for (String reason : cleaned) {
            if (reason.length() < 10 || reason.length() > 500) {
                throw new VerificationValidationException(Map.of("reasons",
                        "each rejection reason must hold 10 to 500 characters after trim"));
            }
        }
        return cleaned;
    }

    private Map<String, Object> approveResult(Long memberId, Long churchId,
            String priorStatus, Long actorId, LocalDateTime effectiveTime,
            String note, Integer version) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("memberId", memberId);
        result.put("churchId", churchId);
        result.put("priorStatus", priorStatus);
        result.put("newStatus", MemberVerificationStatus.VERIFIED);
        result.put("actor", actorId);
        result.put("effectiveTime", effectiveTime.toString());
        if (note != null && !note.isBlank()) {
            result.put("note", note);
        }
        result.put("version", version);
        return result;
    }

    private Map<String, Object> rejectResult(Long memberId, Long churchId,
            String priorStatus, Long actorId, LocalDateTime effectiveTime,
            List<String> reasons, List<String> steps, Integer version) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("memberId", memberId);
        result.put("churchId", churchId);
        result.put("priorStatus", priorStatus);
        result.put("newStatus", MemberVerificationStatus.REJECTED);
        result.put("reasons", reasons);
        result.put("correctionSteps", steps);
        result.put("actor", actorId);
        result.put("effectiveTime", effectiveTime.toString());
        result.put("version", version);
        return result;
    }
}
