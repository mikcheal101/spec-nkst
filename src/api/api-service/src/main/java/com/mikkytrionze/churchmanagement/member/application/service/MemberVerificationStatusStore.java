package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationSubjectNotFoundException;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Status-row persistence and reads for the verification state machine.
 *
 * <p>Every decision commits its status flip in the same transaction as the
 * tier projection, so restricted capabilities re-block at once with no
 * stale-cache permit.
 */
public class MemberVerificationStatusStore {

    private final MemberRepository memberRepository;
    private final MemberVerificationStatusRepository statusRepository;

    public MemberVerificationStatusStore(MemberRepository memberRepository,
            MemberVerificationStatusRepository statusRepository) {
        this.memberRepository = memberRepository;
        this.statusRepository = statusRepository;
    }

    public void upsertStatus(Long memberId, String status, Long actorId, List<String> reasons,
            List<String> steps, long auditId, LocalDateTime effectiveAt) {
        MemberVerificationStatus row = statusRepository.findById(memberId)
                .orElseGet(() -> MemberVerificationStatus.builder()
                        .memberId(memberId)
                        .build());
        row.setStatus(status);
        row.setEffectiveAt(effectiveAt);
        row.setActorId(actorId);
        row.setRejectionReasons(MemberVerificationJson.toJsonArray(reasons));
        row.setCorrectionSteps(MemberVerificationJson.toJsonArray(steps));
        row.setAuditReference(auditId);
        statusRepository.saveAndFlush(row);
        syncGatingTier(memberId, status);
    }

    public void linkStatusAudit(Long memberId, long auditId) {
        MemberVerificationStatus row = statusRepository.findById(memberId)
                .orElseThrow(() -> new IllegalStateException(
                        "Verification status row missing for member " + memberId));
        row.setAuditReference(auditId);
        statusRepository.saveAndFlush(row);
    }

    public MemberVerificationStatus advanceResubmitVersion(Long memberId, Long actorId,
            long auditId, LocalDateTime effectiveAt) {
        MemberVerificationStatus row = statusRepository.findById(memberId)
                .orElseThrow(() -> new IllegalStateException(
                        "Verification status row missing for member " + memberId));
        row.setStatus(MemberVerificationStatus.PENDING_VERIFICATION);
        row.setEffectiveAt(effectiveAt);
        row.setActorId(actorId);
        row.setAuditReference(auditId);
        return statusRepository.saveAndFlush(row);
    }

    public MemberVerificationStatus flipToPendingForRevoke(Long memberId, Long actorId,
            long auditId, LocalDateTime effectiveAt) {
        MemberVerificationStatus row = statusRepository.findById(memberId)
                .orElseThrow(() -> new IllegalStateException(
                        "Verification status row missing for member " + memberId));
        row.setStatus(MemberVerificationStatus.PENDING_VERIFICATION);
        row.setEffectiveAt(effectiveAt);
        row.setActorId(actorId);
        row.setRejectionReasons(MemberVerificationJson.toJsonArray(List.of()));
        row.setCorrectionSteps(MemberVerificationJson.toJsonArray(List.of()));
        row.setAuditReference(auditId);
        return statusRepository.saveAndFlush(row);
    }

    public void syncGatingTier(Long memberId, String targetStatus) {
        Member member = memberRepository.findById(memberId).orElse(null);
        if (member == null) {
            return;
        }
        MemberTier current = member.getTier() == null ? MemberTier.GUEST : member.getTier();
        MemberTier target = gatingTierFor(targetStatus, current);
        if (target == null || target == current) {
            return;
        }
        member.setTier(target);
        member.setTierVersion(
                (member.getTierVersion() == null ? 0L : member.getTierVersion()) + 1);
        memberRepository.saveAndFlush(member);
    }

    private static MemberTier gatingTierFor(String targetStatus, MemberTier current) {
        if (MemberVerificationStatus.VERIFIED.equals(targetStatus)) {
            return current == MemberTier.STANDARD_MEMBER ? MemberTier.VERIFIED_COMMUNICANT : null;
        }
        if (MemberVerificationStatus.PENDING_VERIFICATION.equals(targetStatus)
                || MemberVerificationStatus.REJECTED.equals(targetStatus)) {
            return current == MemberTier.VERIFIED_COMMUNICANT ? MemberTier.STANDARD_MEMBER : null;
        }
        return null;
    }

    public String currentStatusOf(Long memberId) {
        if (memberId == null) {
            return MemberVerificationStatus.ONBOARDING_INCOMPLETE;
        }
        return statusRepository.findById(memberId)
                .map(MemberVerificationStatus::getStatus)
                .filter(MemberVerificationGuards::isKnownStatus)
                .orElse(MemberVerificationStatus.ONBOARDING_INCOMPLETE);
    }

    public Optional<MemberVerificationStatus> currentRowOf(Long memberId) {
        if (memberId == null) {
            return Optional.empty();
        }
        return statusRepository.findById(memberId);
    }

    public Map<String, Object> statusViewOf(Long memberId) {
        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new VerificationSubjectNotFoundException(memberId));
        Optional<MemberVerificationStatus> row = statusRepository.findById(memberId);
        String status = row.map(MemberVerificationStatus::getStatus)
                .filter(MemberVerificationGuards::isKnownStatus)
                .orElse(MemberVerificationStatus.ONBOARDING_INCOMPLETE);
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("memberId", memberId);
        view.put("churchId", member.getChurch().getId());
        view.put("status", status);
        view.put("effectiveTime",
                row.map(MemberVerificationStatus::getEffectiveAt)
                        .map(LocalDateTime::toString)
                        .orElse(null));
        view.put("reasons", row.map(r -> MemberVerificationJson.parseJsonStringList(
                r.getRejectionReasons())).orElseGet(List::of));
        view.put("correctionSteps", row.map(r -> MemberVerificationJson.parseJsonStringList(
                r.getCorrectionSteps())).orElseGet(List::of));
        return view;
    }
}
