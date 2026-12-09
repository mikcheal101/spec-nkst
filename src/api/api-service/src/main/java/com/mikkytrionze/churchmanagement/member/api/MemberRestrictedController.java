package com.mikkytrionze.churchmanagement.member.api;

import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationService;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * T053 (019-member-mobile-onboarding): V2 restricted-feature gate from
 * {@code contracts/verification-contract.md} section 4, narrowed to strict
 * user scope (020-member-classification-tiers).
 *
 * <p>Guards the church-scoped contributions surface behind one decision
 * endpoint: {@code POST /api/v1/members/me/verification/access} with
 * {@code {"feature","churchId"}}. The directory and workflow surfaces are
 * outside user scope and are intentionally NOT gated here: requesting
 * {@code directory_restricted} or {@code workflows_restricted} fails closed
 * with {@code 422 VALIDATION_FAILED}. The server decision is authoritative
 * for direct API calls; the app enables restricted navigation only for
 * {@code verified} (FR-306, FR-307).
 *
 * <p>Fail-closed evaluation order; every denial happens BEFORE any business logic and
 * performs zero writes (read-only member/status lookups only):
 *
 * <ol>
 *   <li>Anonymous principal to {@code 401 UNAUTHENTICATED} (the verification paths are
 *       {@code permitAll} in {@link
 *       com.mikkytrionze.churchmanagement.shared.config.SecurityConfig} precisely so
 *       this controller can emit the contract envelope instead of the generic
 *       entry-point body).</li>
 *   <li>Malformed body (missing/invalid {@code feature} or {@code churchId}) to
 *       {@code 422 VALIDATION_FAILED} with {@code fields}.</li>
 *   <li>Positive church-scope mismatch (known member church differs from the requested
 *       church) to {@code 403 CROSS_CHURCH_DENIED} with zero disclosure of
 *       other-church data. An unknown member church cannot positively mismatch, so it
 *       falls through to the status gate, which still denies.</li>
 *   <li>Any status other than {@code verified} — including missing rows and unknown
 *       stored values, both of which {@link
 *       MemberVerificationService#currentStatusOf(Long)} normalises to {@code
 *       onboarding_incomplete} — to {@code 403 STATUS_GATED} with {@code
 *       currentStatus}/{@code requestedStatus}.</li>
 *   <li>{@code verified} within the member church to {@code 200} with {@code
 *       granted: true}.</li>
 * </ol>
 *
 * <p>Error bodies use the verification-contract envelope ({@code status}, {@code
 * error}, {@code message}, {@code requestId}; transition-style denials add {@code
 * currentStatus}/{@code requestedStatus}) rather than the generic {@code
 * ErrorResponse}, whose {@code error}/{@code code}/{@code correlationId} vocabulary
 * the contract pins do not accept.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/members/me/verification")
@RequiredArgsConstructor
public class MemberRestrictedController {

    /**
     * The only restricted feature in user scope. Directory and workflow
     * surfaces live outside user scope: they are rejected as unknown
     * features ({@code 422 VALIDATION_FAILED}), never granted.
     */
    private static final Set<String> RESTRICTED_FEATURES = Set.of("contributions");

    private final MemberVerificationService verificationService;
    private final SecurityUtils securityUtils;

    /**
     * Authoritative V2 gate: grants only {@code verified} members within their own
     * church. Read-only; denials record no state change.
     *
     * @param body raw request map with {@code feature} and {@code churchId}
     * @return {@code 200} with {@code granted: true}, or the contract denial envelope
     */
    @PostMapping("/access")
    @Transactional(readOnly = true)
    public ResponseEntity<Map<String, Object>> access(@RequestBody(required = false) Map<String, Object> body) {
        if (!isAuthenticated()) {
            return denial(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Authentication required", null);
        }

        Map<String, Object> request = body == null ? Map.of() : body;
        Map<String, String> fields = new LinkedHashMap<>();

        String feature = textOrNull(request.get("feature"));
        if (feature == null) {
            fields.put("feature", "feature is required");
        } else if (!RESTRICTED_FEATURES.contains(feature)) {
            fields.put("feature", "feature must be contributions");
        }

        Long churchId = longOrNull(request.get("churchId"));
        if (churchId == null) {
            fields.put("churchId", "churchId is required");
        }
        if (!fields.isEmpty()) {
            return validationFailed(fields);
        }

        Member member = currentMemberOrNull();
        Long memberId = member == null ? null : member.getId();
        Long memberChurchId = memberChurchIdOrNull(member);

        if (memberChurchId != null && !memberChurchId.equals(churchId)) {
            log.warn("Restricted access cross-church denial for feature");
            return denial(HttpStatus.FORBIDDEN, "CROSS_CHURCH_DENIED",
                    "Request targets a church outside the member scope", null);
        }

        String currentStatus = memberId == null
                ? MemberVerificationStatus.ONBOARDING_INCOMPLETE
                : verificationService.currentStatusOf(memberId);
        if (!MemberVerificationStatus.VERIFIED.equals(currentStatus)) {
            Map<String, Object> denial = denialBody(HttpStatus.FORBIDDEN, "STATUS_GATED",
                    "Current verification status does not permit this restricted feature");
            denial.put("currentStatus", currentStatus);
            denial.put("requestedStatus", MemberVerificationStatus.VERIFIED);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(denial);
        }

        Map<String, Object> granted = new LinkedHashMap<>();
        granted.put("granted", true);
        granted.put("feature", feature);
        granted.put("churchId", churchId);
        granted.put("status", MemberVerificationStatus.VERIFIED);
        return ResponseEntity.ok(granted);
    }

    /**
     * Malformed JSON bodies carry no usable fields; fail closed as a validation
     * denial rather than leaking the framework message.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleUnreadableBody(HttpMessageNotReadableException failed) {
        log.warn("Restricted access unreadable body denied");
        return validationFailed(Map.of("body", "request body must be valid JSON"));
    }

    private boolean isAuthenticated() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null
                && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken);
    }

    private Member currentMemberOrNull() {
        try {
            return securityUtils.getLoggedInUser();
        } catch (RuntimeException notFound) {
            return null;
        }
    }

    private Long memberChurchIdOrNull(Member member) {
        try {
            if (member == null || member.getChurch() == null) {
                return null;
            }
            return member.getChurch().getId();
        } catch (RuntimeException lazy) {
            return null;
        }
    }

    private ResponseEntity<Map<String, Object>> validationFailed(Map<String, String> fields) {
        Map<String, Object> denial = denialBody(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                "Verification access validation failed");
        denial.put("fields", fields);
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(denial);
    }

    private ResponseEntity<Map<String, Object>> denial(HttpStatus status, String code, String message,
            Map<String, Object> extra) {
        Map<String, Object> denial = denialBody(status, code, message);
        if (extra != null) {
            denial.putAll(extra);
        }
        return ResponseEntity.status(status).body(denial);
    }

    private Map<String, Object> denialBody(HttpStatus status, String code, String message) {
        Map<String, Object> denial = new LinkedHashMap<>();
        denial.put("status", status.value());
        denial.put("error", code);
        denial.put("message", message);
        denial.put("requestId", UUID.randomUUID().toString());
        return denial;
    }

    private String textOrNull(Object raw) {
        if (raw instanceof String text && !text.isBlank()) {
            return text;
        }
        return null;
    }

    private Long longOrNull(Object raw) {
        if (raw instanceof Number number) {
            return number.longValue();
        }
        if (raw instanceof String text && !text.isBlank()) {
            try {
                return Long.parseLong(text.trim());
            } catch (NumberFormatException notNumeric) {
                return null;
            }
        }
        return null;
    }
}
