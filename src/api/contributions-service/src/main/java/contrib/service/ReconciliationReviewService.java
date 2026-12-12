package contrib.service;

import contrib.config.ErrorHandler;
import contrib.domain.PaymentReconciliation;
import contrib.domain.PaymentReconciliation.MatchResult;
import contrib.repository.PaymentReconciliationRepository;
import contrib.security.ScopeResolver;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;

// Church-scoped reconciliation review reads for FR-012. Read only: the
// queue never changes a reconciliation, a contribution, or an account.
@Service
public class ReconciliationReviewService {

  private final PaymentReconciliationRepository repository;

  public ReconciliationReviewService(PaymentReconciliationRepository repository) {
    this.repository = Objects.requireNonNull(repository, "repository");
  }

  // One review row. Gateway receipt time presents as createdAt and gateway
  // processing time as updatedAt. No amount, church, or account data leaks.
  public record ReviewItem(Long id, Long contributionId, String gatewayReference,
      String gatewayEventId, MatchResult matchResult, Instant createdAt, Instant updatedAt) {

    // Presents one stored row without exposing its church or account fields.
    static ReviewItem of(PaymentReconciliation row) {
      return new ReviewItem(row.getId(), row.getContributionId(), row.getGatewayReference(),
          row.getGatewayEventId(), row.getMatchResult(), row.getReceivedAt(),
          row.getProcessedAt());
    }
  }

  // Lists the caller church queue newest first with optional filters.
  public List<ReviewItem> queue(
      Map<String, String> filters, ScopeResolver.VerifiedCaller caller) {
    Long churchId = churchIdOf(caller);
    Map<String, String> safe = filters == null ? Map.of() : filters;
    List<PaymentReconciliation> rows = repository.findForReview(churchId,
        parseMatchResult(safe.get("match_result")),
        parseInstant(safe.get("from"), "from"),
        parseInstant(safe.get("to"), "to"));
    return rows.stream().map(ReviewItem::of).toList();
  }

  // Resolves the caller church via ScopeResolver, fail-closed to 403.
  private Long churchIdOf(ScopeResolver.VerifiedCaller caller) {
    try {
      return Long.valueOf(ScopeResolver.resolveChurchScope(caller));
    } catch (ScopeResolver.ScopeDeniedException | NumberFormatException ex) {
      throw new ErrorHandler.ScopeDeniedException();
    }
  }

  // Parses the match result filter case-insensitively, blank means all.
  private MatchResult parseMatchResult(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    try {
      return MatchResult.valueOf(raw.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new ErrorHandler.ValidationFailedException("match_result");
    }
  }

  // Parses one ISO-8601 instant filter, blank means unbounded.
  private Instant parseInstant(String raw, String field) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    try {
      return Instant.parse(raw.trim());
    } catch (Exception ex) {
      throw new ErrorHandler.ValidationFailedException(field);
    }
  }
}
