package com.mikkytrionze.churchmanagement.member.api;

import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.toLong;
import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.toText;
import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.toTextList;

import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationService;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Member verification status, admin approve/reject, and member resubmit.
 *
 * <p>Every transition delegates to {@link MemberVerificationService}; this
 * controller only translates service results and exceptions into the
 * contract error envelope. Review queue, single-submission, and revoke
 * reads live in the sibling review controllers.
 */
@RestController
@RequiredArgsConstructor
public class MemberVerificationController {

    private final MemberVerificationService verificationService;
    private final SecurityUtils securityUtils;

    @GetMapping("/api/v1/members/me/verification/status")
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

    @PostMapping("/api/v1/members/verification/approve")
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

    @PostMapping("/api/v1/members/verification/reject")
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

    @PostMapping("/api/v1/members/me/verification/resubmit")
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
}
