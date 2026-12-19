package com.mikkytrionze.churchmanagement.shared.audit;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Installation-wide audit trail read.
 *
 * <p>Accepts exactly {@code AUDIT:READ}; its legacy aliases {@code CAN_READ_AUDIT} and
 * {@code can_read_audit} are accepted through the shared predicate for pre-canonical
 * rows. No other authority opens this endpoint: it has no church predicate, so any
 * holder sees the whole installation's audit trail (actors, IP addresses, user agents,
 * before/after JSON). This matches the auth-owned endpoint for the same path;
 * church-scoped audit reads belong to the audit ledger service, which resolves church
 * scope from the caller. {@code SETTINGS:READ} and {@code ROLES:READ} deliberately do
 * not grant it.</p>
 */
@RestController
@RequestMapping("/api/v1/audit-logs")
@RequiredArgsConstructor
public class AuditLogController {
    private final RoleAssignmentProvenanceService provenanceService;

    @GetMapping
    @PreAuthorize("@perm.has(authentication,'AUDIT','READ')")
    public Page<AuditLogEntity> list(@RequestParam(required = false) String action,
                                     @RequestParam(required = false) Long actorUserId,
                                     @RequestParam(required = false) Long targetUserId,
                                     @RequestParam(required = false) String correlationId,
                                     Pageable pageable) {
        return provenanceService.search(action, actorUserId, targetUserId, correlationId, pageable);
    }
}
