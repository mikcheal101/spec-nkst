package ledger.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;
import ledger.domain.AuditEvent;
import ledger.config.ErrorHandler;
import ledger.security.ScopeResolver;
import org.springframework.stereotype.Component;

/**
 * Scoped read query. It applies church scope before pagination.
 * Church predicate stays first in WHERE. COUNT uses the same WHERE.
 */
@Component
public class ScopedAuditQuery {

  public static final int MAX_LIMIT = 100;

  private final EntityManager entities;

  public ScopedAuditQuery(EntityManager entities) {
    this.entities = entities;
  }

  /** Optional filters for FR-028. All fields stay null when unused. */
  public record Filters(String actorId, AuditEvent.TargetType targetType, String targetId,
      AuditEvent.Category category, String action, AuditEvent.Outcome outcome,
      UUID correlationId, Instant from, Instant to, Long afterSequence) {
  }

  /** Resolves the caller church subtree in ascending ledger order, or denies. */
  public List<Long> scopedChurchIds(ScopeResolver.VerifiedCaller caller) {
    if (caller == null || !caller.verified() || caller.churchIds().isEmpty()) {
      throw new ScopeResolver.ScopeDeniedException();
    }
    TreeSet<Long> ids = new TreeSet<>();
    for (String church : caller.churchIds()) {
      try {
        ids.add(Long.parseLong(church.trim()));
      } catch (NumberFormatException ex) {
        throw new ScopeResolver.ScopeDeniedException();
      }
    }
    return List.copyOf(ids);
  }

  /**
   * Lists scoped events in stable order with bounded pages.
   * @param caller the verified caller, never null in valid flows
   * @param filters the optional filters, null means no filter
   * @param offset the zero-based offset, negative means zero
   * @param limit the page size, clamped to 100 maximum
   * @return the scoped page in ledger order
   */
  public List<AuditEvent> list(ScopeResolver.VerifiedCaller caller, Filters filters,
      int offset, int limit) {
    List<Long> churchIds = scopedChurchIds(caller);
    CriteriaBuilder builder = entities.getCriteriaBuilder();
    CriteriaQuery<AuditEvent> query = builder.createQuery(AuditEvent.class);
    Root<AuditEvent> root = query.from(AuditEvent.class);
    query.select(root);
    query.where(scopedPredicates(builder, root, churchIds, filters)
        .toArray(new Predicate[0]));
    query.orderBy(builder.asc(root.get("ledgerSequence")), builder.asc(root.get("eventId")));
    TypedQuery<AuditEvent> typed = entities.createQuery(query);
    typed.setFirstResult(sanitizeOffset(offset));
    typed.setMaxResults(clampLimit(limit));
    return List.copyOf(typed.getResultList());
  }

  /**
   * Counts scoped events with the same WHERE as list.
   * @param caller the verified caller, never null in valid flows
   * @param filters the optional filters, null means no filter
   * @return the exact scoped total
   */
  public long count(ScopeResolver.VerifiedCaller caller, Filters filters) {
    List<Long> churchIds = scopedChurchIds(caller);
    CriteriaBuilder builder = entities.getCriteriaBuilder();
    CriteriaQuery<Long> query = builder.createQuery(Long.class);
    Root<AuditEvent> root = query.from(AuditEvent.class);
    query.select(builder.count(root));
    query.where(scopedPredicates(builder, root, churchIds, filters)
        .toArray(new Predicate[0]));
    return entities.createQuery(query).getSingleResult();
  }

  /**
   * Finds one event inside caller scope. Out-of-scope reads return empty.
   * @param caller the verified caller, never null in valid flows
   * @param eventId the event identifier, never null
   * @return the event only when the church scope matches
   */
  public Optional<AuditEvent> findByEventIdInScope(ScopeResolver.VerifiedCaller caller,
      UUID eventId) {
    List<Long> churchIds = scopedChurchIds(caller);
    CriteriaBuilder builder = entities.getCriteriaBuilder();
    CriteriaQuery<AuditEvent> query = builder.createQuery(AuditEvent.class);
    Root<AuditEvent> root = query.from(AuditEvent.class);
    query.select(root);
    query.where(churchPredicate(builder, root, churchIds),
        builder.equal(root.get("eventId"), eventId));
    return entities.createQuery(query).getResultList().stream().findFirst();
  }

  /**
   * Builds the scoped WHERE. Church predicate stays first.
   * @param builder the criteria builder, never null
   * @param root the query root, never null
   * @param churchIds the resolved subtree identifiers
   * @param filters the optional filters, may be null
   * @return the predicates with church predicate first
   */
  private List<Predicate> scopedPredicates(CriteriaBuilder builder, Root<AuditEvent> root,
      List<Long> churchIds, Filters filters) {
    rejectInvertedRange(filters);
    List<Predicate> predicates = new ArrayList<>();
    predicates.add(churchPredicate(builder, root, churchIds));
    if (filters == null) {
      return predicates;
    }
    addText(predicates, builder, root, "actorId", filters.actorId());
    addText(predicates, builder, root, "targetId", filters.targetId());
    addText(predicates, builder, root, "action", filters.action());
    if (filters.targetType() != null) {
      predicates.add(builder.equal(root.get("targetType"), filters.targetType()));
    }
    if (filters.category() != null) {
      predicates.add(builder.equal(root.get("category"), filters.category()));
    }
    if (filters.outcome() != null) {
      predicates.add(builder.equal(root.get("outcome"), filters.outcome()));
    }
    if (filters.correlationId() != null) {
      predicates.add(builder.equal(root.get("correlationId"), filters.correlationId()));
    }
    if (filters.from() != null) {
      predicates.add(builder.greaterThanOrEqualTo(root.get("serverTs"), filters.from()));
    }
    if (filters.to() != null) {
      predicates.add(builder.lessThanOrEqualTo(root.get("serverTs"), filters.to()));
    }
    if (filters.afterSequence() != null) {
      predicates.add(builder.greaterThan(root.get("ledgerSequence"), filters.afterSequence()));
    }
    return predicates;
  }

  // One church uses equality for a direct index lookup. A subtree uses IN
  // over the same leading column, so index A still applies.
  private Predicate churchPredicate(CriteriaBuilder builder, Root<AuditEvent> root,
      List<Long> churchIds) {
    if (churchIds.size() == 1) {
      return builder.equal(root.get("churchId"), churchIds.get(0));
    }
    return root.get("churchId").in(churchIds);
  }

  // Inverted ranges are client errors, so they fail with the validation
  // envelope (HTTP 400) instead of a plain IllegalArgumentException that
  // the handler would map to a retryable fault.
  private void rejectInvertedRange(Filters filters) {
    if (filters != null && filters.from() != null && filters.to() != null
        && filters.from().isAfter(filters.to())) {
      throw new ErrorHandler.ValidationFailedException("to");
    }
  }

  private void addText(List<Predicate> predicates, CriteriaBuilder builder,
      Root<AuditEvent> root, String field, String value) {
    if (value != null && !value.isBlank()) {
      predicates.add(builder.equal(root.get(field), value.trim()));
    }
  }

  private int clampLimit(int limit) {
    if (limit <= 0) {
      return MAX_LIMIT;
    }
    return Math.min(limit, MAX_LIMIT);
  }

  private int sanitizeOffset(int offset) {
    return Math.max(offset, 0);
  }
}
