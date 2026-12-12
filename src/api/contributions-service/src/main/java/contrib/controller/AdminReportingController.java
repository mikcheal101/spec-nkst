package contrib.controller;

import contrib.domain.Contribution;
import contrib.security.SuperAdminGrantStore;
import contrib.service.AdminRoleGuard;
import contrib.service.ReportingService;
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

// Church-scoped reporting reads. The guard denies members before the
// service runs. Delegates filtering to ReportingService.
@RestController
public class AdminReportingController {

  private final ReportingService reporting;
  private final AdminRoleGuard guard;

  public AdminReportingController(ReportingService reporting) {
    this(reporting, new AdminRoleGuard(new SuperAdminGrantStore(Set.of())));
  }

  @Autowired
  public AdminReportingController(ReportingService reporting, AdminRoleGuard guard) {
    this.reporting = Objects.requireNonNull(reporting, "reporting");
    this.guard = Objects.requireNonNull(guard, "guard");
  }

  // Lists scoped records with category, status, and date filters.
  @GetMapping("/admin/contributions")
  public List<Contribution> records(
      @RequestParam(value = "category_id", required = false) String categoryId,
      @RequestParam(value = "status", required = false) String status,
      @RequestParam(value = "from", required = false) String from,
      @RequestParam(value = "to", required = false) String to,
      Authentication caller,
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    AdminRoleGuard.CallerContext context = guard.resolve(caller, authorization);
    guard.requireAdmin(context);
    return reporting.records(filtersOf(categoryId, status, from, to), context.caller());
  }

  // Returns one settled subtotal per currency with zero conversion.
  @GetMapping("/admin/contributions/totals")
  public Map<String, Long> totals(Authentication caller,
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    AdminRoleGuard.CallerContext context = guard.resolve(caller, authorization);
    guard.requireAdmin(context);
    return reporting.totals(context.caller());
  }

  // Forwards every filter to the service, which applies them before pagination.
  private Map<String, String> filtersOf(String categoryId, String status,
      String from, String to) {
    Map<String, String> filters = new LinkedHashMap<>();
    if (categoryId != null && !categoryId.isBlank()) {
      filters.put("category_id", categoryId);
    }
    if (status != null && !status.isBlank()) {
      filters.put("status", status);
    }
    if (from != null && !from.isBlank()) {
      filters.put("from", from);
    }
    if (to != null && !to.isBlank()) {
      filters.put("to", to);
    }
    return filters;
  }
}
