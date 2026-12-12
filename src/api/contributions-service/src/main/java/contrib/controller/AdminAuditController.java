package contrib.controller;

import contrib.config.ErrorHandler;
import contrib.security.ScopeResolver;
import contrib.service.AuditTrailService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// Church-scoped audit trail reads. Delegates filtering to AuditTrailService.
// The /api/v1 form is the gateway path; the bare form is the service path,
// matching every other controller in this service.
@RestController
public class AdminAuditController {

  private final AuditTrailService auditTrail;

  public AdminAuditController(AuditTrailService auditTrail) {
    this.auditTrail = Objects.requireNonNull(auditTrail, "auditTrail");
  }

  // Lists the caller church trail newest first with optional filters.
  @GetMapping({"/admin/audit-events", "/api/v1/admin/audit-events"})
  public List<AuditTrailService.AuditEventView> events(
      @RequestParam(value = "entity_type", required = false) String entityType,
      @RequestParam(value = "action", required = false) String action,
      @RequestParam(value = "from", required = false) String from,
      @RequestParam(value = "to", required = false) String to,
      Authentication caller) {
    ScopeResolver.VerifiedCaller verified = requireCaller(caller);
    return auditTrail.trail(filtersOf(entityType, action, from, to), verified);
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

  // Derives the caller scope from the verified authentication only.
  private ScopeResolver.VerifiedCaller requireCaller(Authentication caller) {
    if (caller == null || !caller.isAuthenticated() || caller.getName() == null
        || caller.getName().isBlank()) {
      throw new ErrorHandler.NoIdentityException();
    }
    return new ScopeResolver.VerifiedCaller(
        caller.getName().trim(), CallerBinding.churchIdsOf(caller), true);
  }
}
