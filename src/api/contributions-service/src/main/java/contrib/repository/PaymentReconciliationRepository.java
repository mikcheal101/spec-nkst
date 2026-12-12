package contrib.repository;

import contrib.domain.PaymentReconciliation;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Insert-and-read store for gateway reconciliation rows.
 * Church identifier stays first in every finder. No cross-church reads.
 */
public interface PaymentReconciliationRepository
    extends Repository<PaymentReconciliation, Long> {

  /**
   * Insert or update one reconciliation row.
   * @param entity the row to store, never null
   * @return the stored row
   */
  PaymentReconciliation save(PaymentReconciliation entity);

  /**
   * Find one row by church and gateway reference.
   * Used to attach gateway callbacks to the originating payment.
   * @param churchId the owning church identifier, never null
   * @param gatewayReference the gateway payment reference, never null
   * @return the row when present in this church
   */
  Optional<PaymentReconciliation> findByChurchIdAndGatewayReference(
      Long churchId, String gatewayReference);

  /**
   * Find one row by church and gateway event identifier.
   * Webhook dedupe: the first delivery wins, later repeats read this row.
   * @param churchId the owning church identifier, never null
   * @param gatewayEventId the gateway webhook event identifier, never null
   * @return the row when this church already handled the event
   */
  Optional<PaymentReconciliation> findByChurchIdAndGatewayEventId(
      Long churchId, String gatewayEventId);

  /**
   * List review rows inside one church, newest receipt first.
   * Every filter is optional: a null match result keeps all results and a
   * null bound leaves that side of the receipt window open.
   * Church predicate applies before any filter. Cross-church access returns
   * empty.
   * @param churchId the owning church identifier, never null
   * @param matchResult the match result to keep, null for all
   * @param fromInstant the inclusive lower receipt bound, null for unbounded
   * @param toInstant the inclusive upper receipt bound, null for unbounded
   * @return the scoped review rows, never null
   */
  @Query("""
      select r from PaymentReconciliation r
      where r.churchId = :churchId
        and (:matchResult is null or r.matchResult = :matchResult)
        and (:fromInstant is null or r.receivedAt >= :fromInstant)
        and (:toInstant is null or r.receivedAt <= :toInstant)
      order by r.receivedAt desc, r.id desc
      """)
  List<PaymentReconciliation> findForReview(@Param("churchId") Long churchId,
      @Param("matchResult") PaymentReconciliation.MatchResult matchResult,
      @Param("fromInstant") Instant fromInstant,
      @Param("toInstant") Instant toInstant);
}
