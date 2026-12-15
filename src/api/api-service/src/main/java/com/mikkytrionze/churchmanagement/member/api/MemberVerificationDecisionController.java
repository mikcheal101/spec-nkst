package com.mikkytrionze.churchmanagement.member.api;

import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.toChurchId;
import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.toReviewPayload;
import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.toReviewVersion;
import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.toSubmissionId;
import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.toText;
import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.toTextList;
import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.submissionAliasIndex;

import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationService;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Church-scoped review decisions with optimistic locking.
 *
 * <p>Scope runs first from the server-side principal; the path submission
 * resolves to a scoped member (anything outside the path church reads as
 * not found with no path echo). Authority, self-approval, version and
 * transition guards live in the service.
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class MemberVerificationDecisionController {

    private final MemberVerificationService verificationService;
    private final SecurityUtils securityUtils;
    private final MemberRepository memberRepository;
    private final JdbcTemplate jdbcTemplate;

    @PostMapping("/api/v1/churches/{churchId}/verifications/{submissionId}/approve")
    public ResponseEntity<Map<String, Object>> approveReview(
            @PathVariable("churchId") String churchIdRaw,
            @PathVariable("submissionId") String submissionIdRaw,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @RequestBody(required = false) Map<String, Object> payload) {
        Long churchId = toChurchId(churchIdRaw);
        if (!securityUtils.hasChurchScope(churchId, true)) {
            throw new AccessDeniedException("Church scope denied");
        }
        Long memberId = scopedReviewMemberId(churchId, submissionIdRaw, key);
        Map<String, Object> fields = payload == null ? Map.of() : payload;
        Map<String, Object> result = verificationService.approve(memberId, churchId,
                toReviewVersion(fields.get("version")),
                toText(fields.get("note")), key);
        return ResponseEntity.ok(toReviewDecision(result, submissionIdRaw));
    }

    @PostMapping("/api/v1/churches/{churchId}/verifications/{submissionId}/reject")
    public ResponseEntity<Map<String, Object>> rejectReview(
            @PathVariable("churchId") String churchIdRaw,
            @PathVariable("submissionId") String submissionIdRaw,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @RequestBody(required = false) Map<String, Object> payload) {
        Long churchId = toChurchId(churchIdRaw);
        if (!securityUtils.hasChurchScope(churchId, true)) {
            throw new AccessDeniedException("Church scope denied");
        }
        Long memberId = scopedReviewMemberId(churchId, submissionIdRaw, key);
        Map<String, Object> fields = payload == null ? Map.of() : payload;
        Map<String, Object> result = verificationService.reject(memberId, churchId,
                toReviewVersion(fields.get("version")),
                toTextList(fields.get("reasons")),
                toTextList(fields.get("correctionSteps")), key);
        return ResponseEntity.ok(toReviewDecision(result, submissionIdRaw));
    }

    @PostMapping("/api/v1/churches/{churchId}/verifications/{submissionId}/resubmit")
    public ResponseEntity<Map<String, Object>> resubmitReview(
            @PathVariable("churchId") String churchIdRaw,
            @PathVariable("submissionId") String submissionIdRaw,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @RequestBody(required = false) Map<String, Object> payload) {
        requireResubmitPrincipal();
        Long churchId = toChurchId(churchIdRaw);
        Long memberId;
        if (securityUtils.hasChurchScope(churchId, true)) {
            memberId = scopedReviewMemberId(churchId, submissionIdRaw, key);
        } else {
            memberId = scopedSelfMemberId(churchId, submissionIdRaw);
            if (!isSelfResubmission(churchId, memberId)) {
                throw new AccessDeniedException("Church scope denied");
            }
        }
        Map<String, Object> fields = payload == null ? Map.of() : payload;
        Map<String, Object> result = verificationService.resubmitReview(memberId,
                churchId, toReviewPayload(fields.get("payload")), key);
        return ResponseEntity.ok(toReviewSubmission(result, churchId));
    }

    private void requireResubmitPrincipal() {
        try {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            boolean anonymous = auth == null || !auth.isAuthenticated()
                    || auth.getAuthorities().stream().anyMatch(granted ->
                            String.valueOf(granted.getAuthority())
                                    .contains("ANONYMOUS"));
            if (anonymous) {
                throw new MemberProfileService.UnauthenticatedException();
            }
        } catch (MemberProfileService.UnauthenticatedException missing) {
            throw missing;
        } catch (RuntimeException lookupFailed) {
            throw new MemberProfileService.UnauthenticatedException();
        }
    }

    private Long scopedSelfMemberId(Long churchId, String submissionIdRaw) {
        try {
            return scopedReviewMemberId(churchId, submissionIdRaw, null);
        } catch (ResourceNotFoundException notFound) {
            throw new AccessDeniedException("Church scope denied");
        }
    }

    private boolean isSelfResubmission(Long churchId, Long memberId) {
        Member caller = securityUtils.getCurrentMemberOrNull();
        if (caller == null || caller.getId() == null || memberId == null) {
            return false;
        }
        if (!caller.getId().equals(memberId)) {
            return false;
        }
        return churchId.equals(callerChurchId(caller.getId()));
    }

    private Long callerChurchId(Long callerId) {
        try {
            return jdbcTemplate.query("SELECT church_id FROM members WHERE id = ?",
                    result -> result.next() ? result.getLong(1) : null, callerId);
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    private Long scopedReviewMemberId(Long churchId, String submissionIdRaw, String key) {
        Integer aliasIndex = submissionAliasIndex(submissionIdRaw);
        Long memberId = numericOrAliasMemberId(churchId, submissionIdRaw);
        if (memberId == null) {
            throw new ResourceNotFoundException("Submission not found");
        }
        Map<String, Object> view;
        try {
            view = verificationService.statusViewOf(memberId);
        } catch (MemberVerificationService.VerificationSubjectNotFoundException unknown) {
            throw new ResourceNotFoundException("Submission not found");
        }
        if (!churchId.equals(view.get("churchId"))) {
            throw new ResourceNotFoundException("Submission not found");
        }
        if (aliasIndex != null) {
            verifyAliasStable(churchId, submissionIdRaw, memberId);
        }
        return memberId;
    }

    private void verifyAliasStable(Long churchId, String submissionIdRaw,
            Long memberId) {
        Long fresh = aliasMemberId(churchId, submissionIdRaw);
        if (!memberId.equals(fresh)) {
            throw new MemberVerificationService.VerificationConflictException(
                    "pending_verification", "verified", null, -1);
        }
    }

    private Long numericOrAliasMemberId(Long churchId, String submissionIdRaw) {
        try {
            return toSubmissionId(submissionIdRaw);
        } catch (ResourceNotFoundException notNumeric) {
            return aliasMemberId(churchId, submissionIdRaw);
        }
    }

    private Long aliasMemberId(Long churchId, String submissionIdRaw) {
        Integer index = submissionAliasIndex(submissionIdRaw);
        if (index == null) {
            return null;
        }
        Page<Member> page = memberRepository.findAllByChurchId(churchId,
                PageRequest.of(0, index, Sort.by("id").ascending()));
        if (page.getContent().size() < index) {
            return null;
        }
        Member member = page.getContent().get(index - 1);
        if (member == null || member.getId() == null
                || !churchId.equals(memberChurchId(member.getId()))) {
            return null;
        }
        return member.getId();
    }

    private Long memberChurchId(Long memberId) {
        try {
            return jdbcTemplate.query("SELECT church_id FROM members WHERE id = ?",
                    result -> result.next() ? result.getLong(1) : null, memberId);
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    private Map<String, Object> toReviewDecision(Map<String, Object> result,
            String submissionIdRaw) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("submissionId", submissionIdRaw);
        body.put("outcome", String.valueOf(result.get("newStatus")));
        body.put("reviewerId", String.valueOf(result.get("actor")));
        body.put("decidedAt", String.valueOf(result.get("effectiveTime")));
        body.put("version", result.get("version"));
        if (result.get("reasons") instanceof List<?> reasons && !reasons.isEmpty()) {
            body.put("reasons", reasons);
        } else if (result.get("reason") instanceof String reason
                && !reason.isBlank()) {
            body.put("reasons", List.of(reason));
        }
        return body;
    }

    private Map<String, Object> toReviewSubmission(Map<String, Object> result,
            Long churchId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", String.valueOf(result.get("memberId")));
        body.put("memberId", String.valueOf(result.get("memberId")));
        body.put("churchId", String.valueOf(churchId));
        body.put("state", String.valueOf(result.get("state")));
        body.put("version", result.get("version"));
        body.put("submittedAt", String.valueOf(result.get("submittedAt")));
        return body;
    }

    /** Malformed versioned-decision input: 400 with no state change and no key echo. */
    @ExceptionHandler(
            MemberVerificationService.VerificationBadRequestException.class)
    public ResponseEntity<Map<String, Object>> handleReviewBadRequest(
            MemberVerificationService.VerificationBadRequestException ex,
            HttpServletRequest request) {
        return reviewError(HttpStatus.BAD_REQUEST, "BAD_REQUEST",
                "Verification review input is malformed", request);
    }

    /** Stale version: 409 with a fixed code; the conflict ledger row is recorded. */
    @ExceptionHandler(
            MemberVerificationService.VerificationConflictException.class)
    public ResponseEntity<Map<String, Object>> handleReviewConflict(
            MemberVerificationService.VerificationConflictException ex,
            HttpServletRequest request) {
        return reviewError(HttpStatus.CONFLICT, "VERSION_CONFLICT",
                ex.getMessage(), request);
    }

    /** Self-decision: 403 with a fixed code and no identifiers in the body. */
    @ExceptionHandler(
            MemberVerificationService.VerificationSelfApprovalException.class)
    public ResponseEntity<Map<String, Object>> handleReviewSelfApproval(
            MemberVerificationService.VerificationSelfApprovalException ex,
            HttpServletRequest request) {
        return reviewError(HttpStatus.FORBIDDEN, "SELF_APPROVAL_DENIED",
                "Reviewers must not decide their own submission", request);
    }

    /** Audit write failed: 500 with dedicated vocabulary, no decision payload. */
    @ExceptionHandler(
            MemberVerificationService.VerificationAuditWriteFailedException.class)
    public ResponseEntity<Map<String, Object>> handleReviewAuditFailed(
            MemberVerificationService.VerificationAuditWriteFailedException ex,
            HttpServletRequest request) {
        return reviewError(HttpStatus.INTERNAL_SERVER_ERROR, "AUDIT_WRITE_FAILED",
                "Verification decision could not be recorded. Please try again later.",
                request);
    }

    private ResponseEntity<Map<String, Object>> reviewError(HttpStatus status,
            String code, String message, HttpServletRequest request) {
        String correlation = request.getHeader("X-Correlation-ID");
        if (correlation == null || correlation.isBlank()) {
            correlation = UUID.randomUUID().toString();
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("correlationId", correlation);
        body.put("error", status.getReasonPhrase());
        body.put("message", message);
        body.put("status", status.value());
        body.put("timestamp", OffsetDateTime.now(ZoneOffset.UTC).toString());
        log.warn("Verification review decision denied -> {} {}", status.value(), code);
        return ResponseEntity.status(status)
                .header("X-Correlation-ID", correlation).body(body);
    }
}
