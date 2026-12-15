package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationAdminOnlyException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationCrossChurchException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationSubjectNotFoundException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationValidationException;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Fail-closed scope guards for the verification transitions.
 *
 * <p>Every denial throws before any read that could write, so denied calls
 * leave the status row and the audit ledger untouched.
 */
public class MemberVerificationGuards {

    static final Set<String> ADMIN_AUTHORITIES = Set.of(
            "ROLE_ADMIN",
            "ROLE_PASTOR",
            "ROLE_CHURCH_ADMIN",
            "ADMIN",
            "PASTOR",
            "CHURCH_ADMIN");

    static final String CLERK_AUTHORITY = "ROLE_CLERK";

    private final MemberRepository memberRepository;
    protected final MemberVerificationStatusRepository statusRepository;
    protected final SecurityUtils securityUtils;

    public MemberVerificationGuards(MemberRepository memberRepository,
            MemberVerificationStatusRepository statusRepository,
            SecurityUtils securityUtils) {
        this.memberRepository = memberRepository;
        this.statusRepository = statusRepository;
        this.securityUtils = securityUtils;
    }

    public void requireIdentifiers(Long memberId, Long churchId) {
        if (memberId == null || churchId == null) {
            Map<String, String> fields = new LinkedHashMap<>();
            if (memberId == null) {
                fields.put("memberId", "memberId is required");
            }
            if (churchId == null) {
                fields.put("churchId", "churchId is required");
            }
            throw new VerificationValidationException(fields);
        }
    }

    public void requireAdmin() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean admin = authentication != null && authentication.getAuthorities().stream()
                .map(granted -> granted.getAuthority())
                .filter(authority -> authority != null)
                .map(authority -> authority.toUpperCase(java.util.Locale.ROOT))
                .anyMatch(ADMIN_AUTHORITIES::contains);
        if (admin) {
            return;
        }
        if (authentication == null
                || authentication.getAuthorities().stream()
                        .map(granted -> granted.getAuthority())
                        .filter(authority -> authority != null)
                        .map(authority -> authority.toUpperCase(java.util.Locale.ROOT))
                        .anyMatch(authority -> authority.contains("ANONYMOUS"))) {
            throw new MemberProfileService.UnauthenticatedException();
        }
        throw new VerificationAdminOnlyException();
    }

    public Member requireMember(Long memberId) {
        return memberRepository.findById(memberId)
                .orElseThrow(() -> new VerificationSubjectNotFoundException(memberId));
    }

    public void requireSameChurch(Member member, Long churchId) {
        Long memberChurchId = member.getChurch() == null ? null : member.getChurch().getId();
        if (!churchId.equals(memberChurchId)) {
            throw new VerificationCrossChurchException();
        }
    }

    public void requireCallerScope(Long churchId) {
        Member caller = securityUtils.getCurrentMemberOrNull();
        if (caller != null && !securityUtils.hasChurchScope(churchId, true)) {
            throw new VerificationCrossChurchException();
        }
    }

    public static boolean isKnownStatus(String status) {
        return MemberVerificationStatus.ONBOARDING_INCOMPLETE.equals(status)
                || MemberVerificationStatus.PENDING_VERIFICATION.equals(status)
                || MemberVerificationStatus.VERIFIED.equals(status)
                || MemberVerificationStatus.REJECTED.equals(status);
    }
}
