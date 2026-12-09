package com.mikkytrionze.churchmanagement.member.api;

import com.mikkytrionze.churchmanagement.member.api.request.CommunicantApprovalRequest;
import com.mikkytrionze.churchmanagement.member.api.request.TierControlRequest;
import com.mikkytrionze.churchmanagement.member.api.request.TierDowngradeRequest;
import com.mikkytrionze.churchmanagement.member.api.request.TierTransitionRequest;
import com.mikkytrionze.churchmanagement.member.api.request.TierUpgradeRequest;
import com.mikkytrionze.churchmanagement.member.api.response.CommunicantSubmissionResponse;
import com.mikkytrionze.churchmanagement.member.api.response.MeTierResponse;
import com.mikkytrionze.churchmanagement.member.api.response.TierTransitionResponse;
import com.mikkytrionze.churchmanagement.member.application.service.MemberTierApprovalService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberTierTransitionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Tier transition endpoints. Every call authenticates first. Authority,
 * scope, version, and prerequisite checks run server-side per request.
 * Denials render the identical 403 body with no data.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/members")
@RequiredArgsConstructor
public class MemberTierController {

    private final MemberTierTransitionService transitionService;
    private final MemberTierApprovalService approvalService;

    /** Generic contract transition handling every permitted operation. */
    @PostMapping({"/tier/transitions", "/tier-transitions"})
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<TierTransitionResponse> transition(
            @Valid @RequestBody TierTransitionRequest request) {
        log.info("Tier transition {} for member {}", request.getOperation(), request.getTargetMemberId());
        return respond(transitionService.transition(request));
    }

    /** Current caller tier re-checked from server-side data. Never a token tier. */
    @GetMapping("/me/tier")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<MeTierResponse> myTier() {
        return ResponseEntity.ok(transitionService.currentCallerTier());
    }

    /** Guest to Standard Member after complete onboarding validation. */
    @PostMapping("/{id}/tier-upgrade")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<TierTransitionResponse> upgrade(@PathVariable("id") Long id,
                                                          @Valid @RequestBody TierUpgradeRequest request) {
        log.info("Tier upgrade for member {}", id);
        return respond(transitionService.upgradeToStandard(id, null, request.getExpectedVersion(), null));
    }

    /** Clerk or admin approval to Verified Communicant. */
    @PostMapping("/{id}/communicant-approval")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<TierTransitionResponse> approve(@PathVariable("id") Long id,
                                                          @Valid @RequestBody CommunicantApprovalRequest request) {
        log.info("Communicant approval for member {}", id);
        return respond(approvalService.approveToVerified(id, null, request.getExpectedVersion()));
    }

    /**
     * Member communicant submission. The caller resolves only from the verified
     * principal; the optional {@code churchId} must equal the caller's own church.
     * Extra body fields are ignored. A submission never changes the tier: complete
     * evidence answers {@code 200 SUBMITTED}, incomplete evidence answers
     * {@code 422 EVIDENCE_INCOMPLETE}. Identity or scope failures fail closed.
     */
    @PostMapping("/me/communicant-submission")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<CommunicantSubmissionResponse> submitCommunicant(
            @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> request = body == null ? Map.of() : body;
        CommunicantSubmissionResponse response =
                approvalService.submitCommunicant(lenientChurchId(request.get("churchId")));
        log.info("Communicant submission for member {}", response.getMemberId());
        HttpStatus status = "SUBMITTED".equals(response.getSubmissionStatus())
                ? HttpStatus.OK : HttpStatus.UNPROCESSABLE_ENTITY;
        return ResponseEntity.status(status)
                .header("X-Correlation-ID", response.getCorrelationId())
                .body(response);
    }

    /**
     * Lenient church id coercion: numbers and numeric strings bind; anything else
     * (absent, blank, malformed, wrong type) falls back to the caller's own church.
     * The service still denies any bound id outside the caller's church, so the
     * leniency can never escalate scope. Never throws, never 500.
     */
    private static Long lenientChurchId(Object raw) {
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

    /** Downgrade by one or more tiers with immediate effect. */
    @PostMapping("/{id}/tier-downgrade")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<TierTransitionResponse> downgrade(@PathVariable("id") Long id,
                                                            @Valid @RequestBody TierDowngradeRequest request) {
        log.info("Tier downgrade for member {}", id);
        return respond(transitionService.downgrade(id, null, request.getExpectedVersion(),
                request.getTargetTier(), request.getReason()));
    }

    /** Suspension to Guest-level access. */
    @PostMapping("/{id}/tier-suspend")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<TierTransitionResponse> suspend(@PathVariable("id") Long id,
                                                          @Valid @RequestBody TierControlRequest request) {
        log.info("Tier suspend for member {}", id);
        return respond(transitionService.suspend(id, null, request.getExpectedVersion(), request.getReason()));
    }

    /** Revocation removing all access including audience ALL. */
    @PostMapping("/{id}/tier-revoke")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<TierTransitionResponse> revoke(@PathVariable("id") Long id,
                                                         @Valid @RequestBody TierControlRequest request) {
        log.info("Tier revoke for member {}", id);
        return respond(transitionService.revoke(id, null, request.getExpectedVersion(), request.getReason()));
    }

    /** Suspension or revocation lift restoring the stored tier. */
    @PostMapping("/{id}/tier-reinstate")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<TierTransitionResponse> reinstate(@PathVariable("id") Long id,
                                                            @Valid @RequestBody TierControlRequest request) {
        log.info("Tier reinstate for member {}", id);
        return respond(transitionService.reinstate(id, null, request.getExpectedVersion()));
    }

    /** Re-invite from REVOKED to GUEST. */
    @PostMapping("/{id}/tier-reinvite")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<TierTransitionResponse> reInvite(@PathVariable("id") Long id,
                                                           @Valid @RequestBody TierControlRequest request) {
        log.info("Tier re-invite for member {}", id);
        return respond(transitionService.reInvite(id, null, request.getExpectedVersion()));
    }

    private ResponseEntity<TierTransitionResponse> respond(TierTransitionResponse response) {
        return ResponseEntity.ok()
                .header("X-Correlation-ID", response.getCorrelationId())
                .body(response);
    }
}
