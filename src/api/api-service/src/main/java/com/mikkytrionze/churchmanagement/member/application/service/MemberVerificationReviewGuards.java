package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationAdminOnlyException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationBadRequestException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationCrossChurchException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationGatedException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationSelfApprovalException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationTransitionException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationValidationException;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.Map;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Review, resubmit, and revoke guards for the verification transitions.
 *
 * <p>Extends the scope guards with the versioned-decision authority, the
 * self-approval block, and the pending/verified gates. Every denial throws
 * before any read that could write.
 */
public class MemberVerificationReviewGuards extends MemberVerificationGuards {

    public MemberVerificationReviewGuards(MemberRepository memberRepository,
            MemberVerificationStatusRepository statusRepository,
            SecurityUtils securityUtils) {
        super(memberRepository, statusRepository, securityUtils);
    }

    public void requireReviewScope(Long memberId, Long churchId) {
        requireIdentifiers(memberId, churchId);
        requireReviewAuthority();
        Member member = requireMember(memberId);
        requireSameChurch(member, churchId);
        requireCallerScope(churchId);
        requireNotSelfReview(member);
    }

    /**
     * Review authority for approve/reject decisions.
     *
     * <p>H6 (intended): a super-admin holding only a super-admin grant
     * (e.g. {@code ROLE_SUPER_ADMIN}) without a church review role
     * ({@code ADMIN}/{@code PASTOR}/{@code CHURCH_ADMIN}/{@code CLERK}
     * family) gets {@code ADMIN_ONLY} here. Super-admin status grants
     * church scope, never review authority, so elevation without an
     * explicit review role fails closed.
     */
    public void requireReviewAuthority() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || isAnonymousReviewer(authentication)) {
            throw new MemberProfileService.UnauthenticatedException();
        }
        boolean permitted = authentication.getAuthorities().stream()
                .map(granted -> granted.getAuthority())
                .filter(authority -> authority != null)
                .map(authority -> authority.toUpperCase(java.util.Locale.ROOT))
                .anyMatch(MemberVerificationReviewGuards::hasReviewAuthority);
        if (!permitted) {
            throw new VerificationAdminOnlyException();
        }
    }

    public void requireNotSelfReview(Member member) {
        Member reviewer = securityUtils.getCurrentMemberOrNull();
        if (reviewer != null
                && reviewer.getId() != null
                && reviewer.getId().equals(member.getId())) {
            throw new VerificationSelfApprovalException();
        }
    }

    private static boolean hasReviewAuthority(String authority) {
        return ADMIN_AUTHORITIES.contains(authority) || CLERK_AUTHORITY.equals(authority);
    }

    private static boolean isAnonymousReviewer(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(granted -> granted.getAuthority())
                .filter(authority -> authority != null)
                .map(authority -> authority.toUpperCase(java.util.Locale.ROOT))
                .anyMatch(authority -> authority.contains("ANONYMOUS"));
    }

    public String requireReviewKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new VerificationBadRequestException(
                    Map.of("idempotencyKey", "Idempotency-Key header is required"));
        }
        return idempotencyKey;
    }

    public int requireReviewVersion(Integer expectedVersion) {
        if (expectedVersion == null || expectedVersion < 1) {
            throw new VerificationBadRequestException(
                    Map.of("version", "version is required and must be at least 1"));
        }
        return expectedVersion;
    }

    public void requirePendingForDecision(String current, String requestedStatus) {
        if (!MemberVerificationStatus.PENDING_VERIFICATION.equals(current)) {
            throw new VerificationTransitionException(current, requestedStatus);
        }
    }

    public void requireResubmitScope(Long memberId, Long churchId) {
        requireIdentifiers(memberId, churchId);
        Member member = requireMember(memberId);
        requireSameChurch(member, churchId);
        if (!isSelfResubmission(member, churchId)) {
            requireCallerScope(churchId);
        }
        requireOwnSubmission(member);
    }

    private boolean isSelfResubmission(Member member, Long churchId) {
        Member caller = securityUtils.getCurrentMemberOrNull();
        if (caller == null || caller.getId() == null) {
            return false;
        }
        if (!caller.getId().equals(member.getId())) {
            return false;
        }
        Long callerChurchId = caller.getChurch() == null
                ? null : caller.getChurch().getId();
        return churchId.equals(callerChurchId);
    }

    public void requireOwnSubmission(Member member) {
        Member caller = securityUtils.getCurrentMemberOrNull();
        if (caller == null || caller.getId() == null
                || !caller.getId().equals(member.getId())) {
            throw new VerificationCrossChurchException();
        }
    }

    public void requireResubmittable(String current) {
        if (!MemberVerificationStatus.REJECTED.equals(current)
                && !MemberVerificationStatus.PENDING_VERIFICATION.equals(current)) {
            throw new VerificationGatedException(current,
                    MemberVerificationStatus.PENDING_VERIFICATION);
        }
    }

    public void requireRevokeScope(Long memberId, Long churchId) {
        requireIdentifiers(memberId, churchId);
        requireRevokeAuthority();
        Member member = requireMember(memberId);
        requireSameChurch(member, churchId);
        requireCallerScope(churchId);
    }

    /**
     * Revoke authority for verified-status revocations.
     *
     * <p>H6 (intended): a super-admin holding only a super-admin grant
     * (e.g. {@code ROLE_SUPER_ADMIN}) without a church admin role
     * ({@code ADMIN}/{@code PASTOR}/{@code CHURCH_ADMIN} family) gets
     * {@code ADMIN_ONLY} here. Super-admin status grants church scope,
     * never revoke authority, so elevation without an explicit admin
     * role fails closed.
     */
    public void requireRevokeAuthority() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || isAnonymousReviewer(authentication)) {
            throw new MemberProfileService.UnauthenticatedException();
        }
        boolean admin = authentication.getAuthorities().stream()
                .map(granted -> granted.getAuthority())
                .filter(authority -> authority != null)
                .map(authority -> authority.toUpperCase(java.util.Locale.ROOT))
                .anyMatch(MemberVerificationReviewGuards::hasRevokeAuthority);
        if (!admin) {
            throw new VerificationAdminOnlyException();
        }
    }

    private static boolean hasRevokeAuthority(String authority) {
        return ADMIN_AUTHORITIES.contains(authority);
    }

    public void requireVerifiedForRevoke(Long memberId, String current, int expected) {
        if (!MemberVerificationStatus.VERIFIED.equals(current)) {
            throw new VerificationTransitionException(current,
                    MemberVerificationStatus.PENDING_VERIFICATION);
        }
        Integer stored = statusRepository.findById(memberId)
                .map(MemberVerificationStatus::getVersion).orElse(null);
        if (stored != null && stored != expected) {
            throw new MemberVerificationExceptions.VerificationConflictException(current,
                    MemberVerificationStatus.PENDING_VERIFICATION, stored, expected);
        }
    }

    public String requireRevokeReason(String reason) {
        String clean = reason == null ? null : reason.trim();
        if (clean == null || clean.length() < 10 || clean.length() > 500) {
            throw new VerificationValidationException(Map.of("reason",
                    "reason must hold 10 to 500 characters after trim"));
        }
        return clean;
    }
}
