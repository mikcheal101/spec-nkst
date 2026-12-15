package com.mikkytrionze.churchmanagement.member.api;

import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.submissionAliasIndex;
import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.toChurchId;
import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.toRevokeReason;
import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.toRevokeVersion;
import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.toSubmissionId;

import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationService;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin-only revoke returning a verified member to pending for re-review.
 *
 * <p>A pastor counts as admin; clerks fail closed with {@code 403} and zero
 * state change. Only {@code verified} moves; anything else fails with
 * {@code 422} and the status stays unchanged.
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class MemberVerificationRevokeController {

    private final MemberRepository memberRepository;
    private final MemberVerificationStatusRepository verificationStatusRepository;
    private final MemberVerificationService verificationService;
    private final SecurityUtils securityUtils;
    private final MemberVerificationQueueAuditSupport auditSupport;

    @PostMapping("/api/v1/churches/{churchId}/verifications/{submissionId}/revoke")
    @Transactional
    public ResponseEntity<Map<String, Object>> revokeVerification(
            @PathVariable("churchId") String churchIdRaw,
            @PathVariable("submissionId") String submissionIdRaw,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @RequestBody(required = false) Map<String, Object> payload,
            HttpServletRequest request) {
        Long churchId = toChurchId(churchIdRaw);
        requireRevokePrincipal();
        if (!securityUtils.hasChurchScope(churchId, true)) {
            throw new AccessDeniedException("Church scope denied");
        }
        if (!isRevokeAdmin()) {
            log.warn("Verification revoke denied: clerk without admin authority");
            throw new AccessDeniedException("Revoke requires church admin");
        }
        Long memberId = numericOrAliasMemberId(churchId, submissionIdRaw);
        if (memberId == null) {
            throw new ResourceNotFoundException("Submission not found");
        }
        Member member = memberRepository.findById(memberId).orElse(null);
        if (member == null || member.getChurch() == null
                || !churchId.equals(member.getChurch().getId())) {
            throw new ResourceNotFoundException("Submission not found");
        }
        return applyRevoke(churchId, memberId, payload, key, request);
    }

    private Long numericOrAliasMemberId(Long churchId, String raw) {
        try {
            return toSubmissionId(raw);
        } catch (ResourceNotFoundException notNumeric) {
            return aliasMemberId(churchId, raw);
        }
    }

    private Long aliasMemberId(Long churchId, String raw) {
        Integer index = submissionAliasIndex(raw);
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
                || member.getChurch() == null
                || !churchId.equals(member.getChurch().getId())) {
            return null;
        }
        return member.getId();
    }

    private ResponseEntity<Map<String, Object>> applyRevoke(Long churchId,
            Long memberId, Map<String, Object> payload, String key,
            HttpServletRequest request) {
        if (key == null || key.isBlank()) {
            return revokeError(HttpStatus.BAD_REQUEST, "BAD_REQUEST",
                    "Idempotency-Key header is required", request);
        }
        Map<String, Object> fields = payload == null ? Map.of() : payload;
        int expected = toRevokeVersion(fields.get("version"));
        if (expected < 1) {
            return revokeError(HttpStatus.BAD_REQUEST, "BAD_REQUEST",
                    "version is required and must be at least 1", request);
        }
        String reason = toRevokeReason(fields.get("reason"));
        if (reason == null) {
            return revokeError(HttpStatus.UNPROCESSABLE_ENTITY, "REASON_RULE",
                    "reason must hold 10 to 500 characters after trim", request);
        }
        MemberVerificationStatus row =
                verificationStatusRepository.findById(memberId).orElse(null);
        String current = row == null ? null : row.getStatus();
        if (!MemberVerificationStatus.VERIFIED.equals(current)) {
            return replayRevoke(memberId, churchId, expected, reason, key,
                    request);
        }
        if (row.getVersion() != null && row.getVersion() != expected) {
            return revokeError(HttpStatus.CONFLICT, "VERSION_CONFLICT",
                    "Verification version is stale; read again and retry", request);
        }
        return persistRevoke(memberId, churchId, expected, reason, key, request);
    }

    private ResponseEntity<Map<String, Object>> persistRevoke(Long memberId,
            Long churchId, int expected, String reason, String key,
            HttpServletRequest request) {
        Map<String, Object> result = verificationService.revoke(memberId,
                churchId, expected, reason, key);
        Long actor = toActor(result.get("actor"));
        auditSupport.emitRevokeAudit(churchId, memberId, actor,
                (Integer) result.get("version"), request);
        return ResponseEntity.ok(revokeBody(memberId, actor, reason, result));
    }

    /**
     * HTTP-level same-key retry after a successful revoke.
     *
     * <p>Scope and admin gates already ran before this point and the service
     * re-checks them first, so unauthorized callers never reach the replay
     * read. A stored {@code SUCCESS} replay for {@code (memberId, key)} is
     * returned with the success envelope and no second write; an unknown key
     * throws and the existing {@code 422 INVALID_TRANSITION} handler fails
     * it closed.
     */
    private ResponseEntity<Map<String, Object>> replayRevoke(Long memberId,
            Long churchId, int expected, String reason, String key,
            HttpServletRequest request) {
        Map<String, Object> result = verificationService.revoke(memberId,
                churchId, expected, reason, key);
        Long actor = toActor(result.get("actor"));
        auditSupport.emitRevokeAudit(churchId, memberId, actor,
                (Integer) result.get("version"), request);
        return ResponseEntity.ok(revokeBody(memberId, actor,
                String.valueOf(result.get("reason")), result));
    }

    private Map<String, Object> revokeBody(Long memberId, Long actor,
            String reason, Map<String, Object> result) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("submissionId", String.valueOf(memberId));
        body.put("outcome", MemberVerificationStatus.PENDING_VERIFICATION);
        body.put("reviewerId", String.valueOf(actor));
        body.put("decidedAt", String.valueOf(result.get("effectiveTime")));
        body.put("version", result.get("version"));
        body.put("reasons", List.of(reason));
        return body;
    }

    private Long toActor(Object raw) {
        if (raw instanceof Number number) {
            return number.longValue();
        }
        return securityUtils.getCurrentUserIdOrNull();
    }

    private void requireRevokePrincipal() {
        try {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            boolean anonymous = auth == null || !auth.isAuthenticated()
                    || auth.getAuthorities().stream().anyMatch(granted ->
                            String.valueOf(granted.getAuthority()).contains("ANONYMOUS"));
            if (anonymous) {
                throw new MemberProfileService.UnauthenticatedException();
            }
        } catch (MemberProfileService.UnauthenticatedException missing) {
            throw missing;
        } catch (RuntimeException lookupFailed) {
            throw new MemberProfileService.UnauthenticatedException();
        }
    }

    private static final Set<String> REVOKE_ADMIN_AUTHORITIES = Set.of(
            "ROLE_ADMIN", "ADMIN", "ROLE_PASTOR", "PASTOR",
            "ROLE_CHURCH_ADMIN", "CHURCH_ADMIN");

    private boolean isRevokeAdmin() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return false;
        }
        return auth.getAuthorities().stream()
                .map(granted -> granted.getAuthority())
                .filter(authority -> authority != null)
                .map(authority -> authority.toUpperCase(java.util.Locale.ROOT))
                .anyMatch(REVOKE_ADMIN_AUTHORITIES::contains);
    }

    @ExceptionHandler(
            MemberVerificationService.VerificationBadRequestException.class)
    public ResponseEntity<Map<String, Object>> handleRevokeBadRequest(
            MemberVerificationService.VerificationBadRequestException ex,
            HttpServletRequest request) {
        return revokeError(HttpStatus.BAD_REQUEST, "BAD_REQUEST",
                "Verification revoke input is malformed", request);
    }

    @ExceptionHandler(
            MemberVerificationService.VerificationValidationException.class)
    public ResponseEntity<Map<String, Object>> handleRevokeValidation(
            MemberVerificationService.VerificationValidationException ex,
            HttpServletRequest request) {
        return revokeError(HttpStatus.UNPROCESSABLE_ENTITY, "REASON_RULE",
                "reason must hold 10 to 500 characters after trim", request);
    }

    @ExceptionHandler(
            MemberVerificationService.VerificationTransitionException.class)
    public ResponseEntity<Map<String, Object>> handleRevokeTransition(
            MemberVerificationService.VerificationTransitionException ex,
            HttpServletRequest request) {
        return revokeError(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_TRANSITION",
                "Only a verified submission can be revoked", request);
    }

    @ExceptionHandler(
            MemberVerificationService.VerificationConflictException.class)
    public ResponseEntity<Map<String, Object>> handleRevokeConflict(
            MemberVerificationService.VerificationConflictException ex,
            HttpServletRequest request) {
        return revokeError(HttpStatus.CONFLICT, "VERSION_CONFLICT",
                "Verification version is stale; read again and retry", request);
    }

    private ResponseEntity<Map<String, Object>> revokeError(HttpStatus status,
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
        log.warn("Verification revoke denied -> {} {}", status.value(), code);
        return ResponseEntity.status(status)
                .header("X-Correlation-ID", correlation).body(body);
    }
}
