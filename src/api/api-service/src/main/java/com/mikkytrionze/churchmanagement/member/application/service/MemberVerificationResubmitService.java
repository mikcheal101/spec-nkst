package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.AuditDuplicateReplayException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationGatedException;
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
 * Member resubmit paths back to {@code pending_verification}.
 *
 * <p>The legacy path routes the full corrected profile through the profile
 * submit (its validation exceptions propagate unchanged); the versioned
 * path stores the correction payload on the audit row and opens a new
 * pending version on the single status row without rewriting history.
 */
public class MemberVerificationResubmitService {

    private final MemberProfileService memberProfileService;
    private final SecurityUtils securityUtils;
    private final MemberVerificationReviewIdempotencySupport reviewKeys;
    private final MemberVerificationReviewGuards guards;
    private final MemberVerificationAuditStore audits;
    private final MemberVerificationReplay replay;
    private final MemberVerificationStatusStore store;

    public MemberVerificationResubmitService(MemberRepository memberRepository,
            MemberVerificationStatusRepository statusRepository,
            MemberProfileService memberProfileService, SecurityUtils securityUtils,
            JdbcTemplate jdbcTemplate,
            MemberVerificationReviewIdempotencySupport reviewKeys) {
        this.memberProfileService = memberProfileService;
        this.securityUtils = securityUtils;
        this.reviewKeys = reviewKeys;
        this.guards = new MemberVerificationReviewGuards(memberRepository, statusRepository,
                securityUtils);
        this.replay = new MemberVerificationReplay(jdbcTemplate, reviewKeys, statusRepository);
        this.audits = new MemberVerificationAuditStore(jdbcTemplate, reviewKeys, replay);
        this.store = new MemberVerificationStatusStore(memberRepository, statusRepository);
    }

    public Map<String, Object> resubmit(Long subjectMemberId, Map<String, Object> profileData,
            Object photoId, String idempotencyKey) {
        if (subjectMemberId == null) {
            throw new VerificationValidationException(
                    Map.of("memberId", "memberId is required"));
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new VerificationValidationException(
                    Map.of("idempotencyKey", "idempotencyKey is required"));
        }
        String current = store.currentStatusOf(subjectMemberId);
        Map<String, Object> found = findResubmitReplay(subjectMemberId, idempotencyKey,
                current);
        if (found != null) {
            return found;
        }
        if (!MemberVerificationStatus.REJECTED.equals(current)) {
            throw new VerificationGatedException(current,
                    MemberVerificationStatus.PENDING_VERIFICATION);
        }
        Map<String, Object> flat = flattenResubmitProfile(profileData, photoId,
                idempotencyKey);
        Map<String, Object> submitResult = memberProfileService.submitProfile(flat);
        Member member = guards.requireMember(subjectMemberId);
        Long churchId = member.getChurch().getId();
        LocalDateTime effectiveAt = store.currentRowOf(subjectMemberId)
                .map(MemberVerificationStatus::getEffectiveAt)
                .orElseGet(MemberVerificationJson::effectiveNow);
        Long actorId = securityUtils.getCurrentUserIdOrNull();
        Object profileId = submitResult.get("profileId");
        return commitResubmit(subjectMemberId, churchId, current, effectiveAt, actorId,
                profileId, idempotencyKey);
    }

    private Map<String, Object> findResubmitReplay(Long subjectMemberId, String idempotencyKey,
            String current) {
        if (reviewKeys.isOutcome(idempotencyKey,
                MemberVerificationStatus.PENDING_VERIFICATION)
                && MemberVerificationStatus.PENDING_VERIFICATION.equals(current)) {
            Map<String, Object> stored = replay.findReplay(subjectMemberId,
                    MemberVerificationStatus.PENDING_VERIFICATION, idempotencyKey);
            if (stored != null) {
                return stored;
            }
        }
        Map<String, Object> found = replay.findReplay(subjectMemberId,
                MemberVerificationStatus.PENDING_VERIFICATION, idempotencyKey);
        if (found != null && MemberVerificationStatus.PENDING_VERIFICATION.equals(current)) {
            return found;
        }
        return null;
    }

    private Map<String, Object> flattenResubmitProfile(Map<String, Object> profileData,
            Object photoId, String idempotencyKey) {
        Map<String, Object> flat = new LinkedHashMap<>();
        if (profileData != null) {
            flat.putAll(profileData);
        }
        if (photoId != null) {
            flat.put("photoId", photoId);
        }
        flat.put("idempotencyKey", idempotencyKey);
        return flat;
    }

    private Map<String, Object> commitResubmit(Long subjectMemberId, Long churchId,
            String current, LocalDateTime effectiveAt, Long actorId, Object profileId,
            String idempotencyKey) {
        final long auditId;
        try {
            auditId = audits.insertAuditGuarded(actorId, subjectMemberId, churchId, current,
                    MemberVerificationStatus.PENDING_VERIFICATION,
                    MemberVerificationJson.envelope(List.of(), List.of(), null, profileId,
                            churchId),
                    idempotencyKey, effectiveAt);
        } catch (AuditDuplicateReplayException raced) {
            return raced.getReplay();
        }
        store.linkStatusAudit(subjectMemberId, auditId);
        store.syncGatingTier(subjectMemberId, MemberVerificationStatus.PENDING_VERIFICATION);
        reviewKeys.record(churchId, subjectMemberId, actorId, idempotencyKey,
                MemberVerificationStatus.PENDING_VERIFICATION);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("memberId", subjectMemberId);
        result.put("churchId", churchId);
        result.put("priorStatus", current);
        result.put("newStatus", MemberVerificationStatus.PENDING_VERIFICATION);
        result.put("submitTime", effectiveAt.toString());
        result.put("profileId", profileId);
        return result;
    }

    public Map<String, Object> resubmitReview(Long memberId, Long churchId,
            Map<String, Object> payload, String idempotencyKey) {
        String key = guards.requireReviewKey(idempotencyKey);
        guards.requireResubmitScope(memberId, churchId);
        String current = store.currentStatusOf(memberId);
        Long actorId = securityUtils.getCurrentUserIdOrNull();
        Map<String, Object> found = replay.findReviewResubmitReplay(memberId, key,
                current);
        if (found != null) {
            return found;
        }
        guards.requireResubmittable(current);
        LocalDateTime now = MemberVerificationJson.effectiveNow();
        final long auditId;
        try {
            auditId = audits.insertAuditGuarded(actorId, memberId, churchId, current,
                    MemberVerificationStatus.PENDING_VERIFICATION,
                    MemberVerificationJson.resubmitEnvelope(payload, churchId), key, now);
        } catch (AuditDuplicateReplayException raced) {
            return replay.resubmitReplayView(raced.getReplay(),
                    replay.currentVersionOf(memberId));
        }
        MemberVerificationStatus saved =
                store.advanceResubmitVersion(memberId, actorId, auditId, now);
        store.syncGatingTier(memberId, MemberVerificationStatus.PENDING_VERIFICATION);
        reviewKeys.record(churchId, memberId, actorId, key,
                MemberVerificationStatus.PENDING_VERIFICATION);
        return resubmitReviewResult(memberId, churchId, current, actorId, now,
                saved.getVersion());
    }

    private Map<String, Object> resubmitReviewResult(Long memberId, Long churchId,
            String priorStatus, Long actorId, LocalDateTime submittedAt,
            Integer version) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("memberId", memberId);
        result.put("churchId", churchId);
        result.put("priorStatus", priorStatus);
        result.put("newStatus", MemberVerificationStatus.PENDING_VERIFICATION);
        result.put("state", MemberVerificationStatus.PENDING_VERIFICATION);
        result.put("actor", actorId);
        result.put("submittedAt", submittedAt.toString());
        result.put("version", version);
        return result;
    }
}
