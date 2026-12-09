package com.mikkytrionze.churchmanagement.member.api;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.TierAccessGuard;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Fail-closed tier edges for single-item reads in strict user scope
 * (contributions, announcements).
 *
 * <p>The backend owns tier and scope checks; the owning services own
 * content. There is no per-item audience metadata in this service, so both
 * reads enforce one uniform endpoint-level threshold — Verified
 * Communicant — re-checked from server-side data on every request.
 * Per-matrix Guest-all and Standard-eligible reads are enforced in the
 * owning announcement/content services; this shim stays Verified-only
 * because it carries no audience metadata. The resource id is never
 * classified (no name/substring sniffing) and never
 * echoed beyond the granted response: an insufficient tier and a
 * nonexistent resource share the identical 403 denial, while a granted read
 * returns only the requested id, so no existence signal leaks in either
 * direction. Sermon/media reads are outside user scope and have no mapping
 * here. Revoked denies every resource; suspended reads as Guest-level
 * access and is therefore denied.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class TierResourceController {

    private final SecurityUtils securityUtils;
    private final MemberRepository memberRepository;
    private final TierAccessGuard tierAccessGuard;

    /** Single contribution read. Verified communicants only, fail-closed. */
    @GetMapping("/contributions/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Map<String, String>> contribution(@PathVariable("id") String id) {
        log.info("Contribution read requested");
        requireCommunicant();
        return ResponseEntity.ok(Map.of("id", id));
    }

    /** Single announcement read. Verified communicants only, fail-closed. */
    @GetMapping("/announcements/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Map<String, String>> announcement(@PathVariable("id") String id) {
        log.info("Announcement read requested");
        requireCommunicant();
        return ResponseEntity.ok(Map.of("id", id));
    }

    private void requireCommunicant() {
        Member fresh = freshCaller();
        tierAccessGuard.requireCommunicantAccess(fresh.getId(), churchOf(fresh));
    }

    private Member freshCaller() {
        Member actor = securityUtils.getCurrentMemberOrNull();
        if (actor == null || actor.getId() == null) {
            throw new TierDenialProblem();
        }
        return memberRepository.findById(actor.getId()).orElseThrow(TierDenialProblem::new);
    }

    private Long churchOf(Member fresh) {
        return fresh.getChurch() == null ? null : fresh.getChurch().getId();
    }
}
