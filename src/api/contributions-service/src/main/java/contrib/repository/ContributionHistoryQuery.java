package contrib.repository;

import contrib.domain.Contribution;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * Filtered history reads over one church and one member (FR-026, FR-027).
 *
 * <p>Church and member predicates always run first, so a foreign tenant or a
 * foreign member matches nothing. Category, status, currency, and the date
 * window are optional. Totals group by currency over settled matches only:
 * NGN, USD, and GBP are never added together and no combined key exists.
 */
@Component
public class ContributionHistoryQuery {

  @PersistenceContext
  private EntityManager entities;

  /** One history request. A null filter is unbounded. */
  public record Filter(Long churchId, Long memberId, Long categoryId,
      Contribution.Status status, Contribution.Currency currency,
      Instant from, Instant to, int page, int size) {
    public Filter {
      Objects.requireNonNull(churchId, "churchId");
      Objects.requireNonNull(memberId, "memberId");
      if (page < 0) {
        throw new IllegalArgumentException("page stays non-negative");
      }
      if (size < 1) {
        throw new IllegalArgumentException("size stays positive");
      }
    }
  }

  /** One page plus the full match count and the settled per-currency totals. */
  public record HistoryPage(List<Contribution> items, long totalItems,
      Map<String, Long> totals) {
  }

  /** Built predicate plus its bound parameters. */
  record Where(String jpql, Map<String, Object> params) {
  }

  /**
   * Reads one page, the total match count, and the per-currency totals.
   *
   * @param filter the scoped filters, never null
   * @return the page with totals, never null
   */
  public HistoryPage read(Filter filter) {
    Objects.requireNonNull(filter, "filter");
    Where where = where(filter);
    TypedQuery<Contribution> items = entities.createQuery(
        "SELECT c FROM Contribution c" + where.jpql()
            + " ORDER BY c.createdAt DESC, c.id DESC", Contribution.class);
    bind(items, where.params());
    items.setFirstResult(offset(filter));
    items.setMaxResults(filter.size());
    TypedQuery<Long> count = entities.createQuery(
        "SELECT COUNT(c) FROM Contribution c" + where.jpql(), Long.class);
    bind(count, where.params());
    TypedQuery<Object[]> totals = entities.createQuery(
        "SELECT c.currency, SUM(c.amountMinor) FROM Contribution c" + where.jpql()
            + " AND c.status = :settled GROUP BY c.currency", Object[].class);
    bind(totals, where.params());
    totals.setParameter("settled", Contribution.Status.SETTLED);
    return new HistoryPage(items.getResultList(), count.getSingleResult(),
        totalsOf(totals.getResultList()));
  }

  // Church and member first, then only the filters the caller supplied.
  static Where where(Filter filter) {
    StringBuilder jpql = new StringBuilder(
        " WHERE c.churchId = :churchId AND c.memberId = :memberId");
    Map<String, Object> params = new LinkedHashMap<>();
    params.put("churchId", filter.churchId());
    params.put("memberId", filter.memberId());
    add(jpql, params, "categoryId", "c.categoryId = :categoryId", filter.categoryId());
    add(jpql, params, "status", "c.status = :status", filter.status());
    add(jpql, params, "currency", "c.currency = :currency", filter.currency());
    add(jpql, params, "fromInstant", "c.createdAt >= :fromInstant", filter.from());
    add(jpql, params, "toInstant", "c.createdAt < :toInstant", filter.to());
    return new Where(jpql.toString(), params);
  }

  private static void add(StringBuilder jpql, Map<String, Object> params, String name,
      String clause, Object value) {
    if (value == null) {
      return;
    }
    jpql.append(" AND ").append(clause);
    params.put(name, value);
  }

  private static void bind(TypedQuery<?> query, Map<String, Object> params) {
    params.forEach(query::setParameter);
  }

  private static Map<String, Long> totalsOf(List<Object[]> rows) {
    Map<String, Long> totals = new LinkedHashMap<>();
    for (Object[] row : rows) {
      totals.put(((Contribution.Currency) row[0]).name(), ((Number) row[1]).longValue());
    }
    return totals;
  }

  // Zero-based page to a row offset, saturating instead of overflowing.
  private static int offset(Filter filter) {
    long offset = (long) filter.page() * filter.size();
    return offset > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) offset;
  }
}
