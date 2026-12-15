package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.AuditDuplicateReplayException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationValidationException;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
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
 * Legacy admin approve/reject transitions on the verification state machine.
 *
 * <p>Approve moves {@code pending_verification} to {@code verified} and
 * reject moves it to {@code rejected} with at least one reason. Repeats
 * carrying a recorded key return the stored result; repeats without a key
 * on an already-moved member fail as an invalid transition.
 */
public class MemberVerificationLegacyDecisions {

    private final SecurityUtils securityUtils;
    private final MemberVerificationReviewIdempotencySupport reviewKeys;
    private final MemberVerificationReviewGuards guards;
    private final MemberVerificationAuditStore audits;
    private final MemberVerificationReplay replay;
    private final MemberVerificationStatusStore store;

    public MemberVerificationLegacyDecisions(MemberRepository memberRepository,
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

    public Map<String, Object> approve(Long memberId, Long churchId, String note,
            String idempotencyKey) {
        guards.requireIdentifiers(memberId, churchId);
        guards.requireAdmin();
        Member member = guards.requireMember(memberId);
        guards.requireSameChurch(member, churchId);
        guards.requireCallerScope(churchId);
        String current = store.currentStatusOf(memberId);
        if (reviewKeys.isOutcome(idempotencyKey, MemberVerificationStatus.VERIFIED)
                && MemberVerificationStatus.VERIFIED.equals(current)) {
            Map<String, Object> stored = replay.findReplay(memberId,
                    MemberVerificationStatus.VERIFIED, idempotencyKey);
            if (stored != null) {
                return stored;
            }
        }
        Map<String, Object> found = replay.findReplay(memberId,
                MemberVerificationStatus.VERIFIED, idempotencyKey);
        if (found != null && MemberVerificationStatus.VERIFIED.equals(current)) {
            return found;
        }
        guards.requirePendingForDecision(current, MemberVerificationStatus.VERIFIED);
        LocalDateTime now = MemberVerificationJson.effectiveNow();
        Long actorId = securityUtils.getCurrentUserIdOrNull();
        return commitApproval(memberId, churchId, current, note, idempotencyKey, now,
                actorId);
    }

    private Map<String, Object> commitApproval(Long memberId, Long churchId, String current,
            String note, String idempotencyKey, LocalDateTime now, Long actorId) {
        final long auditId;
        try {
            auditId = audits.insertAuditGuarded(actorId, memberId, churchId, current,
                    MemberVerificationStatus.VERIFIED, MemberVerificationJson.envelope(
                            List.of(), List.of(), note, null, churchId), idempotencyKey, now);
        } catch (AuditDuplicateReplayException raced) {
            return raced.getReplay();
        }
        store.upsertStatus(memberId, MemberVerificationStatus.VERIFIED, actorId, List.of(),
                List.of(), auditId, now);
        reviewKeys.record(churchId, memberId, actorId, idempotencyKey,
                MemberVerificationStatus.VERIFIED);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("memberId", memberId);
        result.put("churchId", churchId);
        result.put("priorStatus", current);
        result.put("newStatus", MemberVerificationStatus.VERIFIED);
        result.put("actor", actorId);
        result.put("effectiveTime", now.toString());
        if (note != null && !note.isBlank()) {
            result.put("note", note);
        }
        return result;
    }

    public Map<String, Object> reject(Long memberId, Long churchId, List<String> reasons,
            List<String> correctionSteps, String idempotencyKey) {
        guards.requireIdentifiers(memberId, churchId);
        guards.requireAdmin();
        Member member = guards.requireMember(memberId);
        guards.requireSameChurch(member, churchId);
        guards.requireCallerScope(churchId);
        String current = store.currentStatusOf(memberId);
        if (reviewKeys.isOutcome(idempotencyKey, MemberVerificationStatus.REJECTED)
                && MemberVerificationStatus.REJECTED.equals(current)) {
            Map<String, Object> stored = replay.findReplay(memberId,
                    MemberVerificationStatus.REJECTED, idempotencyKey);
            if (stored != null) {
                return stored;
            }
        }
        Map<String, Object> found = replay.findReplay(memberId,
                MemberVerificationStatus.REJECTED, idempotencyKey);
        if (found != null && MemberVerificationStatus.REJECTED.equals(current)) {
            return found;
        }
        guards.requirePendingForDecision(current, MemberVerificationStatus.REJECTED);
        List<String> cleanReasons = MemberVerificationJson.cleanTextList(reasons);
        if (cleanReasons.isEmpty()) {
            throw new VerificationValidationException(
                    Map.of("reasons", "at least one rejection reason is required"));
        }
        List<String> cleanSteps = MemberVerificationJson.cleanTextList(correctionSteps);
        LocalDateTime now = MemberVerificationJson.effectiveNow();
        Long actorId = securityUtils.getCurrentUserIdOrNull();
        return commitRejection(memberId, churchId, current, cleanReasons, cleanSteps,
                idempotencyKey, now, actorId);
    }

    private Map<String, Object> commitRejection(Long memberId, Long churchId, String current,
            List<String> cleanReasons, List<String> cleanSteps, String idempotencyKey,
            LocalDateTime now, Long actorId) {
        final long auditId;
        try {
            auditId = audits.insertAuditGuarded(actorId, memberId, churchId, current,
                    MemberVerificationStatus.REJECTED, MemberVerificationJson.envelope(
                            cleanReasons, cleanSteps, null, null, churchId), idempotencyKey,
                    now);
        } catch (AuditDuplicateReplayException raced) {
            return raced.getReplay();
        }
        store.upsertStatus(memberId, MemberVerificationStatus.REJECTED, actorId, cleanReasons,
                cleanSteps, auditId, now);
        reviewKeys.record(churchId, memberId, actorId, idempotencyKey,
                MemberVerificationStatus.REJECTED);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("memberId", memberId);
        result.put("churchId", churchId);
        result.put("priorStatus", current);
        result.put("newStatus", MemberVerificationStatus.REJECTED);
        result.put("reasons", cleanReasons);
        result.put("correctionSteps", cleanSteps);
        result.put("actor", actorId);
        result.put("effectiveTime", now.toString());
        return result;
    }
}
