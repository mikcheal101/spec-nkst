package contrib.controller;

import contrib.security.SuperAdminGrantStore;
import contrib.service.AdminRoleGuard;
import contrib.service.AuditTrailService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// Church-scoped audit trail reads. The guard denies members before the
// service runs. Delegates filtering to AuditTrailService.
// The /api/v1 form is the gateway path; the bare form is the service path,
// matching every other controller in this service.
@RestController
public class AdminAuditController {

  private final AuditTrailService auditTrail;
  private final AdminRoleGuard guard;

  public AdminAuditController(AuditTrailService auditTrail) {
    this(auditTrail, new AdminRoleGuard(new SuperAdminGrantStore(Set.of())));
  }

  @Autowired
  public AdminAuditController(AuditTrailService auditTrail, AdminRoleGuard guard) {
    this.auditTrail = Objects.requireNonNull(auditTrail, "auditTrail");
    this.guard = Objects.requireNonNull(guard, "guard");
  }

  // Lists the caller church trail newest first with optional filters.
  @GetMapping({"/admin/audit-events", "/api/v1/admin/audit-events"})
  public List<AuditTrailService.AuditEventView> events(
      @RequestParam(value = "entity_type", required = false) String entityType,
      @RequestParam(value = "action", required = false) String action,
      @RequestParam(value = "from", required = false) String from,
      @RequestParam(value = "to", required = false) String to,
      Authentication caller,
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    AdminRoleGuard.CallerContext context = guard.resolve(caller, authorization);
    guard.requireAdmin(context);
    return auditTrail.trail(filtersOf(entityType, action, from, to), context.caller());
  }

  // Forwards every filter to the service, which validates and applies them.
  private Map<String, String> filtersOf(String entityType, String action,
      String from, String to) {
    Map<String, String> filters = new LinkedHashMap<>();
    put(filters, "entity_type", entityType);
    put(filters, "action", action);
    put(filters, "from", from);
    put(filters, "to", to);
    return filters;
  }

  // Adds one filter only when it carries a visible value.
  private void put(Map<String, String> filters, String key, String value) {
    if (value != null && !value.isBlank()) {
      filters.put(key, value);
    }
  }
}
