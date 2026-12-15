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
 * same-key concurrent repeat fails closed as an invalid transition with no
 * second audit row.
 */
public class MemberVerificationRevokeService {

    private final SecurityUtils securityUtils;
    private final MemberVerificationReviewGuards guards;
    private final MemberVerificationAuditStore audits;
    private final MemberVerificationStatusStore store;

    public MemberVerificationRevokeService(MemberRepository memberRepository,
            MemberVerificationStatusRepository statusRepository,
            SecurityUtils securityUtils, JdbcTemplate jdbcTemplate,
            MemberVerificationReviewIdempotencySupport reviewKeys) {
        this.securityUtils = securityUtils;
        this.guards = new MemberVerificationReviewGuards(memberRepository, statusRepository,
                securityUtils);
        MemberVerificationReplay replay = new MemberVerificationReplay(jdbcTemplate,
                reviewKeys, statusRepository);
        this.audits = new MemberVerificationAuditStore(jdbcTemplate, reviewKeys, replay);
        this.store = new MemberVerificationStatusStore(memberRepository, statusRepository);
    }

    public Map<String, Object> revoke(Long memberId, Long churchId,
            Integer expectedVersion, String reason, String idempotencyKey) {
        guards.requireReviewKey(idempotencyKey);
        int expected = guards.requireReviewVersion(expectedVersion);
        guards.requireRevokeScope(memberId, churchId);
        String current = store.currentStatusOf(memberId);
        guards.requireVerifiedForRevoke(memberId, current, expected);
        String cleanReason = guards.requireRevokeReason(reason);
        LocalDateTime now = MemberVerificationJson.effectiveNow();
        Long actorId = securityUtils.getCurrentUserIdOrNull();
        final long auditId;
        try {
            auditId = audits.insertAuditGuarded(actorId, memberId, churchId, current,
                    MemberVerificationStatus.PENDING_VERIFICATION,
                    MemberVerificationJson.envelope(List.of(cleanReason), List.of(), null,
                            null, churchId),
                    idempotencyKey, now);
        } catch (AuditDuplicateReplayException duplicate) {
            throw new VerificationTransitionException(store.currentStatusOf(memberId),
                    MemberVerificationStatus.PENDING_VERIFICATION);
        }
        MemberVerificationStatus saved =
                store.flipToPendingForRevoke(memberId, actorId, auditId, now);
        store.syncGatingTier(memberId, MemberVerificationStatus.PENDING_VERIFICATION);
        return revokeResult(memberId, churchId, current, actorId, now, cleanReason,
                saved.getVersion());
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
