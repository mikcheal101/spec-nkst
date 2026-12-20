package com.mikkytrionze.churchmanagement.shared.audit;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Installation-wide audit trail read.
 *
 * <p>Accepts exactly the {@code AUDIT:READ} authority; its legacy aliases
 * {@code CAN_READ_AUDIT} and {@code can_read_audit} are accepted for pre-canonical rows.
 * There is no role bypass: {@code ROLE_SUPER_ADMIN}/{@code SUPER_ADMIN} are rejected
 * like every other authority that is not one of the three above, and
 * {@code SETTINGS:READ} and {@code ROLES:READ} deliberately do not grant it. The gate is
 * the authority list itself rather than the shared {@code @perm} predicate, matching the
 * auth-owned endpoint for the same path (FR-043a). This endpoint has no church
 * predicate, so any admitted caller sees the whole installation's audit trail (actors,
 * IP addresses, user agents, before/after JSON); church-scoped audit reads belong to the
 * audit ledger service, which resolves church scope from the caller.</p>
 */
@RestController
@RequestMapping("/api/v1/audit-logs")
@RequiredArgsConstructor
public class AuditLogController {
    private final RoleAssignmentProvenanceService provenanceService;

    @GetMapping
    @PreAuthorize("hasAuthority('AUDIT:READ') or hasAuthority('CAN_READ_AUDIT') "
            + "or hasAuthority('can_read_audit')")
    public Page<AuditLogEntity> list(@RequestParam(required = false) String action,
                                     @RequestParam(required = false) Long actorUserId,
                                     @RequestParam(required = false) Long targetUserId,
                                     @RequestParam(required = false) String correlationId,
                                     Pageable pageable) {
        return provenanceService.search(action, actorUserId, targetUserId, correlationId, pageable);
    }
}
