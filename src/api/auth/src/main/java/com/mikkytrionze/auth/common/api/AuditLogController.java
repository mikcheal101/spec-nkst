package com.mikkytrionze.auth.common.api;

import com.mikkytrionze.auth.common.domain.model.AuditLog;
import com.mikkytrionze.auth.common.domain.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/audit-logs")
@RequiredArgsConstructor
public class AuditLogController {
    private final AuditLogRepository repo;
    private final com.mikkytrionze.auth.common.application.service.RateLimitService rateLimitService;

    @GetMapping
    @PreAuthorize("hasAuthority('AUDIT:READ') or hasAuthority('SETTINGS:READ') "
            + "or hasAuthority('can_read_settings') or hasAuthority('ROLES:READ') "
            + "or hasAuthority('can_read_roles')")
    public Page<AuditLog> list(@RequestParam(required = false) String action,
                               @RequestParam(required = false) String actor,
                               @RequestParam(required = false) Long actorUserId,
                               @RequestParam(required = false) Long targetUserId,
                               @RequestParam(required = false) String correlationId,
                               Pageable pageable,
                               jakarta.servlet.http.HttpServletRequest request) {
        rateLimitService.check("audit:list:" + request.getRemoteAddr(), 60, 1);
        return repo.search(blankToNull(action), blankToNull(actor), actorUserId,
                targetUserId == null ? null : String.valueOf(targetUserId),
                targetUserId == null ? null : "USER",
                blankToNull(correlationId), pageable);
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
