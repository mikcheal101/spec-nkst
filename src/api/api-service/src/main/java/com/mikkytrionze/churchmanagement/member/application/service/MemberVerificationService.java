package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Member verification state machine facade.
 *
 * <p>Owns the admin-only transition table plus the versioned review,
 * resubmit, and revoke paths. Transition logic lives in the focused
 * decision services; this facade preserves the contract surface and
 * extends the shared exception vocabulary so existing references keep
 * resolving. A status change and its audit event commit in the same
 * local transaction.
 */
@Service
@Transactional(noRollbackFor = MemberVerificationExceptions.VerificationConflictException.class)
public class MemberVerificationService extends MemberVerificationExceptions {

    private final MemberVerificationDecisionService decisions;
    private final MemberVerificationLegacyDecisions legacy;
    private final MemberVerificationResubmitService resubmits;
    private final MemberVerificationRevokeService revokes;
    private final MemberVerificationStatusStore store;

    public MemberVerificationService(MemberRepository memberRepository,
            MemberVerificationStatusRepository verificationStatusRepository,
            MemberProfileService memberProfileService,
            SecurityUtils securityUtils,
            JdbcTemplate jdbcTemplate) {
        MemberVerificationReviewIdempotencySupport reviewKeys =
                new MemberVerificationReviewIdempotencySupport(jdbcTemplate);
        this.decisions = new MemberVerificationDecisionService(memberRepository,
                verificationStatusRepository, securityUtils, jdbcTemplate, reviewKeys);
        this.legacy = new MemberVerificationLegacyDecisions(memberRepository,
                verificationStatusRepository, securityUtils, jdbcTemplate, reviewKeys);
        this.resubmits = new MemberVerificationResubmitService(memberRepository,
                verificationStatusRepository, memberProfileService, securityUtils,
                jdbcTemplate, reviewKeys);
        this.revokes = new MemberVerificationRevokeService(memberRepository,
                verificationStatusRepository, securityUtils, jdbcTemplate, reviewKeys);
        this.store = new MemberVerificationStatusStore(memberRepository,
                verificationStatusRepository);
    }

    public Map<String, Object> approve(Long memberId, Long churchId,
            Integer expectedVersion, String note, String idempotencyKey) {
        return decisions.approve(memberId, churchId, expectedVersion, note, idempotencyKey);
    }

    public Map<String, Object> reject(Long memberId, Long churchId,
            Integer expectedVersion, List<String> reasons,
            List<String> correctionSteps, String idempotencyKey) {
        return decisions.reject(memberId, churchId, expectedVersion, reasons,
                correctionSteps, idempotencyKey);
    }

    public Map<String, Object> approve(
            Long memberId, Long churchId, String note, String idempotencyKey) {
        return legacy.approve(memberId, churchId, note, idempotencyKey);
    }

    public Map<String, Object> reject(Long memberId, Long churchId, List<String> reasons,
            List<String> correctionSteps, String idempotencyKey) {
        return legacy.reject(memberId, churchId, reasons, correctionSteps, idempotencyKey);
    }

    public Map<String, Object> resubmit(Long subjectMemberId, Map<String, Object> profileData,
            Object photoId, String idempotencyKey) {
        return resubmits.resubmit(subjectMemberId, profileData, photoId, idempotencyKey);
    }

    public Map<String, Object> resubmitReview(Long memberId, Long churchId,
            Map<String, Object> payload, String idempotencyKey) {
        return resubmits.resubmitReview(memberId, churchId, payload, idempotencyKey);
    }

    public Map<String, Object> revoke(Long memberId, Long churchId,
            Integer expectedVersion, String reason, String idempotencyKey) {
        return revokes.revoke(memberId, churchId, expectedVersion, reason, idempotencyKey);
    }

    @Transactional(readOnly = true)
    public String currentStatusOf(Long memberId) {
        return store.currentStatusOf(memberId);
    }

    @Transactional(readOnly = true)
    public Optional<MemberVerificationStatus> currentRowOf(Long memberId) {
        return store.currentRowOf(memberId);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> statusViewOf(Long memberId) {
        return store.statusViewOf(memberId);
    }
}
