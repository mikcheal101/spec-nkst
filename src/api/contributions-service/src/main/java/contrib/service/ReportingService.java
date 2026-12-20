package contrib.service;

import contrib.config.ErrorHandler;
import contrib.domain.Contribution;
import contrib.repository.ContributionRepository;
import contrib.security.ScopeResolver;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;

// Church-scoped reporting reads for FR-014 and SC-005.
@Service
public class ReportingService {

  private final ContributionRepository repository;
  private final TotalsPresenter presenter;

  public ReportingService(ContributionRepository repository, TotalsPresenter presenter) {
    this.repository = Objects.requireNonNull(repository, "repository");
    this.presenter = Objects.requireNonNull(presenter, "presenter");
  }

  // Lists scoped records with category, status, and date filters.
  public List<Contribution> records(
      Map<String, String> filters, ScopeResolver.VerifiedCaller caller) {
    Long churchId = churchIdOf(caller);
    Map<String, String> safe = filters == null ? Map.of() : filters;
    Long categoryId = parseCategory(safe.get("category_id"));
    Contribution.Status status = parseStatus(safe.get("status"));
    Instant from = parseInstant(safe.get("from"), "from");
    Instant to = parseInstant(safe.get("to"), "to");
    List<Contribution> base = queryBase(churchId, categoryId, status);
    return applyRemaining(base, categoryId, status, from, to);
  }

  // Returns one settled subtotal per currency with zero conversion.
  public Map<String, Long> totals(ScopeResolver.VerifiedCaller caller) {
    Long churchId = churchIdOf(caller);
    return presenter.subtotals(repository.findByChurchId(churchId));
  }

  // Resolves the caller church via ScopeResolver, fail-closed to 403.
  private Long churchIdOf(ScopeResolver.VerifiedCaller caller) {
    try {
      return Long.valueOf(ScopeResolver.resolveChurchScope(caller));
    } catch (ScopeResolver.ScopeDeniedException | NumberFormatException ex) {
      throw new ErrorHandler.ScopeDeniedException();
    }
  }

  // Applies category and status filters in the DB query before pagination.
  private List<Contribution> queryBase(
      Long churchId, Long categoryId, Contribution.Status status) {
    if (categoryId != null) {
      return repository.findByChurchIdAndCategoryId(churchId, categoryId);
    }
    if (status != null) {
      return repository.findByChurchIdAndStatus(churchId, status);
    }
    return repository.findByChurchId(churchId);
  }

  // Applies the filters not covered by the DB query plus the date range.
  private List<Contribution> applyRemaining(List<Contribution> base,
      Long categoryId, Contribution.Status status, Instant from, Instant to) {
    if (base == null || base.isEmpty()) {
      return List.of();
    }
    List<Contribution> kept = new ArrayList<>(base.size());
    for (Contribution gift : base) {
      if (gift != null && matches(gift, categoryId, status, from, to)) {
        kept.add(gift);
      }
    }
    return List.copyOf(kept);
  }

  // Reports true when one record passes every active filter.
  private boolean matches(Contribution gift, Long categoryId,
      Contribution.Status status, Instant from, Instant to) {
    if (categoryId != null && !categoryId.equals(gift.getCategoryId())) {
      return false;
    }
    if (status != null && status != gift.getStatus()) {
      return false;
    }
    Instant created = gift.getCreatedAt();
    return withinRange(created, from, to);
  }

  // True when one creation instant falls inside the active bounds.
  private static boolean withinRange(Instant created, Instant from, Instant to) {
    if (from != null && (created == null || created.isBefore(from))) {
      return false;
    }
    return to == null || (created != null && !created.isAfter(to));
  }

  // Parses the category filter, blank means unfiltered.
  private Long parseCategory(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    try {
      return Long.valueOf(raw.trim());
    } catch (NumberFormatException ex) {
      throw new ErrorHandler.ValidationFailedException("category_id");
    }
  }

  // Parses the status filter case-insensitively, blank means unfiltered.
  private Contribution.Status parseStatus(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    try {
      return Contribution.Status.valueOf(raw.trim().toUpperCase());
    } catch (IllegalArgumentException ex) {
      throw new ErrorHandler.ValidationFailedException("status");
    }
  }

  // Parses one ISO-8601 date filter, blank means unbounded.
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
