package contrib.controller;

import contrib.config.ErrorHandler;
import contrib.domain.Contribution;
import contrib.security.ScopeResolver;
import contrib.service.ReportingService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// Church-scoped reporting reads. Delegates filtering to ReportingService.
@RestController
public class AdminReportingController {

  private final ReportingService reporting;

  public AdminReportingController(ReportingService reporting) {
    this.reporting = Objects.requireNonNull(reporting, "reporting");
  }

  // Lists scoped records with category, status, and date filters.
  @GetMapping("/admin/contributions")
  public List<Contribution> records(
      @RequestParam(value = "category_id", required = false) String categoryId,
      @RequestParam(value = "status", required = false) String status,
      @RequestParam(value = "from", required = false) String from,
      @RequestParam(value = "to", required = false) String to,
      Authentication caller) {
    ScopeResolver.VerifiedCaller verified = requireCaller(caller);
    return reporting.records(filtersOf(categoryId, status, from, to), verified);
  }

  // Returns one settled subtotal per currency with zero conversion.
  @GetMapping("/admin/contributions/totals")
  public Map<String, Long> totals(Authentication caller) {
    return reporting.totals(requireCaller(caller));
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
