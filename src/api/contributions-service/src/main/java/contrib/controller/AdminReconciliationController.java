package contrib.controller;

import contrib.security.SuperAdminGrantStore;
import contrib.service.AdminRoleGuard;
import contrib.service.ReconciliationReviewService;
import contrib.service.ReconciliationReviewService.ReviewItem;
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

// Church-scoped reconciliation review queue for FR-012. Read only: it
// exposes no mutation, so an admin can inspect a mismatch but never rewrite it.
// The guard denies members before the service runs.
@RestController
public class AdminReconciliationController {

  private final ReconciliationReviewService review;
  private final AdminRoleGuard guard;

  public AdminReconciliationController(ReconciliationReviewService review) {
    this(review, new AdminRoleGuard(new SuperAdminGrantStore(Set.of())));
  }

  @Autowired
  public AdminReconciliationController(ReconciliationReviewService review,
      AdminRoleGuard guard) {
    this.review = Objects.requireNonNull(review, "review");
    this.guard = Objects.requireNonNull(guard, "guard");
  }

  // Lists gateway reconciliations of the caller church, newest first.
  // The edge exposes this as GET /api/v1/admin/reconciliations.
  @GetMapping("/admin/reconciliations")
  public List<ReviewItem> queue(
      @RequestParam(value = "match_result", required = false) String matchResult,
      @RequestParam(value = "from", required = false) String from,
      @RequestParam(value = "to", required = false) String to,
      Authentication caller,
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    AdminRoleGuard.CallerContext context = guard.resolve(caller, authorization);
    guard.requireAdmin(context);
    return review.queue(filtersOf(matchResult, from, to), context.caller());
  }

  // Forwards each present filter. A blank value means unfiltered.
  private Map<String, String> filtersOf(String matchResult, String from, String to) {
    Map<String, String> filters = new LinkedHashMap<>();
    if (matchResult != null && !matchResult.isBlank()) {
      filters.put("match_result", matchResult);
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
