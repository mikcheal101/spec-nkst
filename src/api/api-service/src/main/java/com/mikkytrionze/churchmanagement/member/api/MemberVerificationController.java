package com.mikkytrionze.churchmanagement.member.api;

import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationService;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * T054 (019-member-mobile-onboarding): V1/V3/V4/V5 verification endpoints.
 *
 * <p>Exposes the verification contract ({@code contracts/verification-contract.md} v1.0.0)
 * status read plus the admin approve/reject and member resubmit transitions. Every transition
 * delegates to {@link MemberVerificationService} (T052 owns the state machine, the
 * {@code INVALID_TRANSITION} semantics and the double-tap-safe idempotent replay); this
 * controller only translates service results and service exceptions into the contract error
 * envelope ({@code status}/{@code error}/{@code message}/{@code requestId}, plus
 * {@code currentStatus}/{@code requestedStatus} on transition errors,
 * {@code conflictingField} on conflicts and {@code fields} on validation failures).
 *
 * <p>V2 restricted-feature access is owned by T053
 * ({@code MemberRestrictedController}) and is intentionally not implemented here.
 *
 * <p>Replay fidelity: successful transition results are returned exactly as the service
 * builds them (Jackson serialises the insertion-ordered map as-is; no timestamp
 * reformatting, no extra keys such as {@code requestId} on success bodies) so an
 * idempotent replay stays byte-identical to the first application.
 *
 * <p>Scope: V5 resolves the resubmitting member from the verified principal only, never
 * from client input. A principal with no member row is fail-closed as
 * {@code 401 UNAUTHENTICATED}, mirroring the profile story assumption that member rows
 * are created by provisioning, never by self-asserted calls.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/members")
@RequiredArgsConstructor
public class MemberVerificationController {

    private final MemberVerificationService verificationService;
    private final SecurityUtils securityUtils;

    // ---------------------------------------------------------------------------------
    // V1 — Read status
    // ---------------------------------------------------------------------------------

    /**
     * Returns the member verification status driving the correct status screen.
     * Read-only: never creates state.
     */
    @GetMapping("/me/verification/status")
    public ResponseEntity<Map<String, Object>> readStatus() {
        Member member = currentMember();
        Map<String, Object> view =
                new LinkedHashMap<>(verificationService.statusViewOf(member.getId()));
        String status = String.valueOf(view.get("status"));
        if (MemberVerificationStatus.REJECTED.equals(status)) {
            view.put("resubmitAction", true);
        } else if (MemberVerificationStatus.ONBOARDING_INCOMPLETE.equals(status)) {
            view.put("startAction", true);
        }
        return ResponseEntity.ok(view);
    }

    // ---------------------------------------------------------------------------------
    // V3 — Admin approve: pending_verification to verified
    // ---------------------------------------------------------------------------------

    /**
     * Moves a member from {@code pending_verification} to {@code verified}.
     * Repeats with the same {@code idempotencyKey} return the stored result;
     * repeats without a key on an already {@code verified} member return
     * {@code 422 INVALID_TRANSITION}.
     */
    @PostMapping("/verification/approve")
    public ResponseEntity<Map<String, Object>> approve(
            @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> request = body == null ? Map.of() : body;
        Map<String, Object> result = verificationService.approve(
                toLong(request.get("memberId")),
                toLong(request.get("churchId")),
                toText(request.get("note")),
                toText(request.get("idempotencyKey")));
        return ResponseEntity.ok(result);
    }

    // ---------------------------------------------------------------------------------
    // V4 — Admin reject: pending_verification to rejected with at least one reason
    // ---------------------------------------------------------------------------------

    /**
     * Moves a member from {@code pending_verification} to {@code rejected}.
     * A rejection without a reason fails with {@code 422 VALIDATION_FAILED} and
     * the status stays {@code pending_verification}.
     */
    @PostMapping("/verification/reject")
    public ResponseEntity<Map<String, Object>> reject(
            @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> request = body == null ? Map.of() : body;
        Map<String, Object> result = verificationService.reject(
                toLong(request.get("memberId")),
                toLong(request.get("churchId")),
                toTextList(request.get("reasons")),
                toTextList(request.get("correctionSteps")),
                toText(request.get("idempotencyKey")));
        return ResponseEntity.ok(result);
    }

    // ---------------------------------------------------------------------------------
    // V5 — Member resubmit after rejection: rejected to pending_verification
    // ---------------------------------------------------------------------------------

    /**
     * Resubmits a rejected member with the full corrected profile. The member is
     * resolved from the verified principal, never from client input. Retries with
     * the same {@code idempotencyKey} create one pending request.
     */
    @PostMapping("/me/verification/resubmit")
    public ResponseEntity<Map<String, Object>> resubmit(
            @RequestBody(required = false) Map<String, Object> body) {
        Member member = currentMember();
        Map<String, Object> request = body == null ? Map.of() : body;
        Object profileData = request.get("profileData");
        Map<String, Object> profile;
        if (profileData instanceof Map<?, ?> raw) {
            Map<String, Object> flattened = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : raw.entrySet()) {
                if (entry.getKey() != null) {
                    flattened.put(String.valueOf(entry.getKey()), entry.getValue());
                }
            }
            profile = flattened;
        } else {
            profile = Map.of();
        }
        Map<String, Object> result = verificationService.resubmit(
                member.getId(), profile, request.get("photoId"),
                toText(request.get("idempotencyKey")));
        return ResponseEntity.ok(result);
    }

    // ---------------------------------------------------------------------------------
    // Identity
    // ---------------------------------------------------------------------------------

    private Member currentMember() {
        Member member;
        try {
            member = securityUtils.getCurrentMemberOrNull();
        } catch (RuntimeException lookupFailed) {
            throw new MemberProfileService.UnauthenticatedException();
        }
        if (member == null || member.getChurch() == null
                || member.getChurch().getId() == null) {
            throw new MemberProfileService.UnauthenticatedException();
        }
        return member;
    }

    // ---------------------------------------------------------------------------------
    // Contract envelope exception mapping (scoped to this controller; the shared
    // GlobalExceptionHandler keeps its own vocabulary for the other surfaces)
    // ---------------------------------------------------------------------------------

    /** No member identity for the verified principal: fail closed. */
    @ExceptionHandler(MemberProfileService.UnauthenticatedException.class)
    public ResponseEntity<Map<String, Object>> handleUnauthenticated(
            MemberProfileService.UnauthenticatedException ex, HttpServletRequest request) {
        return contractError(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED",
                "Authentication required", request, Map.of());
    }

    /** Caller lacks admin authority: no state change. */
    @ExceptionHandler(MemberVerificationService.VerificationAdminOnlyException.class)
    public ResponseEntity<Map<String, Object>> handleAdminOnly(
            MemberVerificationService.VerificationAdminOnlyException ex,
            HttpServletRequest request) {
        return contractError(HttpStatus.FORBIDDEN, "ADMIN_ONLY", ex.getMessage(), request,
                Map.of());
    }

    /** Target church differs from the member church: no disclosure, no state change. */
    @ExceptionHandler({
        MemberVerificationService.VerificationCrossChurchException.class,
        MemberProfileService.CrossChurchException.class
    })
    public ResponseEntity<Map<String, Object>> handleCrossChurch(
            RuntimeException ex, HttpServletRequest request) {
        return contractError(HttpStatus.FORBIDDEN, "CROSS_CHURCH_DENIED", ex.getMessage(),
                request, Map.of());
    }

    /** Current status does not permit the member action: status unchanged. */
    @ExceptionHandler(MemberVerificationService.VerificationGatedException.class)
    public ResponseEntity<Map<String, Object>> handleGated(
            MemberVerificationService.VerificationGatedException ex,
            HttpServletRequest request) {
        return contractError(HttpStatus.FORBIDDEN, "STATUS_GATED", ex.getMessage(), request,
                Map.of("currentStatus", ex.getCurrentStatus(),
                        "requestedStatus", ex.getRequestedStatus()));
    }

    /** Requested move is not in the transition table: status unchanged. */
    @ExceptionHandler(MemberVerificationService.VerificationTransitionException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidTransition(
            MemberVerificationService.VerificationTransitionException ex,
            HttpServletRequest request) {
        return contractError(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_TRANSITION",
                ex.getMessage(), request, Map.of("currentStatus", ex.getCurrentStatus(),
                        "requestedStatus", ex.getRequestedStatus()));
    }

    /**
     * Missing or invalid input, including an unknown member identifier: the
     * verification contract defines no {@code 404}, so an unknown member is
     * treated as a malformed identifier. No state change.
     */
    @ExceptionHandler(MemberVerificationService.VerificationValidationException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(
            MemberVerificationService.VerificationValidationException ex,
            HttpServletRequest request) {
        return contractError(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                "Verification input validation failed", request,
                Map.of("fields", ex.getFields()));
    }

    /** Unknown member identifier: mapped to {@code 422 VALIDATION_FAILED}, never 404. */
    @ExceptionHandler(MemberVerificationService.VerificationSubjectNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleSubjectNotFound(
            MemberVerificationService.VerificationSubjectNotFoundException ex,
            HttpServletRequest request) {
        return contractError(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                ex.getMessage(), request,
                Map.of("fields", Map.of("memberId", ex.getMessage())));
    }

    /** Corrected profile still incomplete or invalid: lists each field. */
    @ExceptionHandler(MemberProfileService.ProfileValidationException.class)
    public ResponseEntity<Map<String, Object>> handleProfileValidation(
            MemberProfileService.ProfileValidationException ex, HttpServletRequest request) {
        return contractError(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                "Verification resubmit validation failed", request,
                Map.of("fields", ex.getFields()));
    }

    /** Corrected phone/email already exists: names the conflicting field. */
    @ExceptionHandler(MemberProfileService.ContactConflictException.class)
    public ResponseEntity<Map<String, Object>> handleContactConflict(
            MemberProfileService.ContactConflictException ex, HttpServletRequest request) {
        return contractError(HttpStatus.CONFLICT, ex.getCode(), ex.getMessage(), request,
                Map.of("conflictingField", ex.getConflictingField()));
    }

    /** Profile locked while pending/verified: unreachable from resubmit (which gates
     * non-rejected statuses first), mapped to the profile-story code defensively. */
    @ExceptionHandler(MemberProfileService.ProfileLockedException.class)
    public ResponseEntity<Map<String, Object>> handleProfileLocked(
            MemberProfileService.ProfileLockedException ex, HttpServletRequest request) {
        return contractError(HttpStatus.FORBIDDEN, "STATUS_LOCKED", ex.getMessage(), request,
                Map.of("status", ex.getStatus()));
    }

    private ResponseEntity<Map<String, Object>> contractError(HttpStatus status, String code,
            String message, HttpServletRequest request, Map<String, Object> extras) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", status.value());
        body.put("error", code);
        body.put("message", message == null || message.isBlank() ? code : message);
        body.put("requestId", UUID.randomUUID().toString());
        if (extras != null) {
            body.putAll(extras);
        }
        log.warn("Verification {} {} -> {} {}", request.getMethod(), request.getRequestURI(),
                status.value(), code);
        return ResponseEntity.status(status).body(body);
    }

    // ---------------------------------------------------------------------------------
    // Lenient request coercion: malformed identifiers fail as 422, never 400/500
    // ---------------------------------------------------------------------------------

    private static Long toLong(Object raw) {
        if (raw instanceof Number number) {
            return number.longValue();
        }
        if (raw instanceof String text && !text.isBlank()) {
            try {
                return Long.valueOf(text.trim());
            } catch (NumberFormatException notNumeric) {
                return null;
            }
        }
        return null;
    }

    private static String toText(Object raw) {
        if (raw instanceof String text && !text.isBlank()) {
            return text;
        }
        return null;
    }

    private static List<String> toTextList(Object raw) {
        if (raw instanceof List<?> list) {
            List<String> cleaned = new ArrayList<>();
            for (Object item : list) {
                if (item != null) {
                    cleaned.add(String.valueOf(item));
                }
            }
            return cleaned;
        }
        return null;
    }
}
