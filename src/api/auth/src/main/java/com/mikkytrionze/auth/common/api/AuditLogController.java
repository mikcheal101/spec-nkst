package com.mikkytrionze.auth.common.api;

import com.mikkytrionze.auth.common.domain.model.AuditLog;
import com.mikkytrionze.auth.common.domain.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;

/**
 * Auth-local audit trail read endpoint.
 *
 * <p>Accepts exactly the {@code AUDIT:READ} permission; its legacy aliases
 * {@code CAN_READ_AUDIT} and {@code can_read_audit} are accepted for pre-canonical rows.
 * No other authority opens this endpoint: it has no church predicate, so any holder sees
 * the whole installation's audit trail (actors, IP addresses, user agents, before/after
 * JSON). {@code AUDIT:READ} is the dedicated portal read permission (FR-043a) and no
 * default role holds it; church-scoped audit reads belong to the audit ledger service,
 * which resolves church scope from the caller.
 */
@RestController
@RequestMapping("/api/v1/audit-logs")
@RequiredArgsConstructor
public class AuditLogController {
    private final AuditLogRepository repo;
    private final com.mikkytrionze.auth.common.application.service.RateLimitService rateLimitService;

    @GetMapping
    @PreAuthorize("hasAuthority('AUDIT:READ') or hasAuthority('CAN_READ_AUDIT') "
            + "or hasAuthority('can_read_audit')")
    public Page<AuditLog> list(@RequestParam(required = false) String action,
                               @RequestParam(required = false) String actor,
                               @RequestParam(required = false) Long actorUserId,
                               @RequestParam(required = false) Long targetUserId,
                               @RequestParam(required = false) String correlationId,
                               Pageable pageable,
                               Principal principal) {
        // Key by authenticated principal, not the socket address: behind the nginx ingress
        // every request shares the nginx pod IP, which turned the budget into one bucket for
        // the whole portal. The limiter is single-dimension per call, so a per-source check
        // would reintroduce that shared ceiling; the principal is the meaningful dimension.
        rateLimitService.check("audit:list:" + principal.getName(), 60, 1);
        return repo.search(blankToNull(action), blankToNull(actor), actorUserId,
                targetUserId == null ? null : String.valueOf(targetUserId),
                targetUserId == null ? null : "USER",
                blankToNull(correlationId), pageable);
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
