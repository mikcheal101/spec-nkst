package ledger.repository;

import java.util.List;
import ledger.domain.AuditEvent;
import ledger.security.ScopeResolver;
import org.springframework.stereotype.Component;

/**
 * Indexed list query for FR-028. It delegates to ScopedAuditQuery.
 * WHERE applies church identifier first, then filters, per indexes A-F.
 * ORDER BY uses ledger sequence, then event identifier. No other order.
 * COUNT uses the same WHERE as list for exact totals.
 */
@Component
public class AuditListQuery {

  /** Stable ledger order. It matches index A prefix. */
  public static final String STABLE_ORDER = "ledger_sequence ASC, event_id ASC";

  private final ScopedAuditQuery scoped;

  public AuditListQuery(ScopedAuditQuery scoped) {
    this.scoped = scoped;
  }

  /** One bounded page with its exact total. */
  public record Page(List<AuditEvent> items, long total) {
    public Page {
      items = List.copyOf(items);
    }
  }

  /**
   * Lists scoped events in stable ledger order with bounded pages.
   * @param caller the verified caller, never null in valid flows
   * @param filters the optional filters, null means no filter
   * @param offset the zero-based offset, negative means zero
   * @param limit the page size, clamped to 100 maximum
   * @return the scoped page in ledger order
   */
  public List<AuditEvent> list(ScopeResolver.VerifiedCaller caller,
      ScopedAuditQuery.Filters filters, int offset, int limit) {
    return scoped.list(caller, filters, offset, limit);
  }

  /**
   * Counts scoped events with the same WHERE as list.
   * @param caller the verified caller, never null in valid flows
   * @param filters the optional filters, null means no filter
   * @return the exact scoped total
   */
  public long count(ScopeResolver.VerifiedCaller caller,
      ScopedAuditQuery.Filters filters) {
    return scoped.count(caller, filters);
  }

  /**
   * Reads one page with its total from a single filter set.
   * @param caller the verified caller, never null in valid flows
   * @param filters the optional filters, null means no filter
   * @param offset the zero-based offset, negative means zero
   * @param limit the page size, clamped to 100 maximum
   * @return the items plus the exact total
   */
  public Page page(ScopeResolver.VerifiedCaller caller,
      ScopedAuditQuery.Filters filters, int offset, int limit) {
    List<AuditEvent> items = scoped.list(caller, filters, offset, limit);
    long total = scoped.count(caller, filters);
    return new Page(List.copyOf(items), total);
  }
}
