package com.mikkytrionze.churchmanagement.shared.audit;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/audit-logs")
@RequiredArgsConstructor
public class AuditLogController {
    private final RoleAssignmentProvenanceService provenanceService;

    @GetMapping
    @PreAuthorize("@perm.has(authentication,'SETTINGS','READ') or @perm.has(authentication,'ROLES','READ')")
    public Page<AuditLogEntity> list(@RequestParam(required = false) String action,
                                     @RequestParam(required = false) Long actorUserId,
                                     @RequestParam(required = false) Long targetUserId,
                                     @RequestParam(required = false) String correlationId,
                                     Pageable pageable) {
        return provenanceService.search(action, actorUserId, targetUserId, correlationId, pageable);
    }
}
