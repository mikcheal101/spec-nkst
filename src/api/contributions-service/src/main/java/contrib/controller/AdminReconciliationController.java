package contrib.controller;

import contrib.config.ErrorHandler;
import contrib.security.ScopeResolver;
import contrib.service.ReconciliationReviewService;
import contrib.service.ReconciliationReviewService.ReviewItem;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// Church-scoped reconciliation review queue for FR-012. Read only: it
// exposes no mutation, so an admin can inspect a mismatch but never rewrite it.
@RestController
public class AdminReconciliationController {

  private final ReconciliationReviewService review;

  public AdminReconciliationController(ReconciliationReviewService review) {
    this.review = Objects.requireNonNull(review, "review");
  }

  // Lists gateway reconciliations of the caller church, newest first.
  // The edge exposes this as GET /api/v1/admin/reconciliations.
  @GetMapping("/admin/reconciliations")
  public List<ReviewItem> queue(
      @RequestParam(value = "match_result", required = false) String matchResult,
      @RequestParam(value = "from", required = false) String from,
      @RequestParam(value = "to", required = false) String to,
      Authentication caller) {
    return review.queue(filtersOf(matchResult, from, to), requireCaller(caller));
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
