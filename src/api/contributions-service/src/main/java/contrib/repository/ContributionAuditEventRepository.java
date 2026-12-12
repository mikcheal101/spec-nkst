package contrib.repository;

import contrib.domain.ContributionAuditEvent;
import contrib.domain.ContributionAuditEvent.EntityType;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Append-only store for contribution audit events.
 * It permits save and read only. It permits no update and no delete.
 * Church identifier stays first in every finder. No cross-church reads.
 */
public interface ContributionAuditEventRepository
    extends Repository<ContributionAuditEvent, Long> {

  /**
   * Append one audit event.
   * @param entity the event to append, never null
   * @return the stored event
   */
  ContributionAuditEvent save(ContributionAuditEvent entity);

  /**
   * List events for one church in recorded order.
   * @param churchId the owning church identifier, never null
   * @return the church events in recorded order
   */
  List<ContributionAuditEvent> findByChurchIdOrderByOccurredAtAsc(Long churchId);

  /**
   * List events for one church and entity type in recorded order.
   * @param churchId the owning church identifier, never null
   * @param entityType the audited entity type, never null
   * @return the matching events in recorded order
   */
  List<ContributionAuditEvent> findByChurchIdAndEntityTypeOrderByOccurredAtAsc(
      Long churchId, String entityType);

  /**
   * List events for one church, entity type, and action in recorded order.
   * @param churchId the owning church identifier, never null
   * @param entityType the audited entity type, never null
   * @param action the audited action, never null
   * @return the matching events in recorded order
   */
  List<ContributionAuditEvent> findByChurchIdAndEntityTypeAndActionOrderByOccurredAtAsc(
      Long churchId, String entityType, String action);

  /**
   * List events for one church inside a time range in recorded order.
   * @param churchId the owning church identifier, never null
   * @param from the range start inclusive, never null
   * @param to the range end inclusive, never null
   * @return the matching events in recorded order
   */
  List<ContributionAuditEvent> findByChurchIdAndOccurredAtBetweenOrderByOccurredAtAsc(
      Long churchId, Instant from, Instant to);

  /**
   * List events for one church, entity type, and time range in recorded order.
   * @param churchId the owning church identifier, never null
   * @param entityType the audited entity type, never null
   * @param from the range start inclusive, never null
   * @param to the range end inclusive, never null
   * @return the matching events in recorded order
   */
  List<ContributionAuditEvent> findByChurchIdAndEntityTypeAndOccurredAtBetweenOrderByOccurredAtAsc(
      Long churchId, String entityType, Instant from, Instant to);

  /**
   * Search one church trail newest first with optional exact filters.
   * A null filter is unbounded. Church identifier stays the first predicate.
   * @param churchId the owning church identifier, never null
   * @param entityType the audited entity type, null for every type
   * @param action the audited action, null for every action
   * @param from the range start inclusive, null for unbounded
   * @param to the range end inclusive, null for unbounded
   * @return matching events newest first, never null
   */
  @Query("""
      SELECT e FROM ContributionAuditEvent e
      WHERE e.churchId = :churchId
        AND (:entityType IS NULL OR e.entityType = :entityType)
        AND (:action IS NULL OR e.action = :action)
        AND (:fromTime IS NULL OR e.occurredAt >= :fromTime)
        AND (:toTime IS NULL OR e.occurredAt <= :toTime)
      ORDER BY e.occurredAt DESC, e.id DESC
      """)
  List<ContributionAuditEvent> search(
      @Param("churchId") Long churchId,
      @Param("entityType") EntityType entityType,
      @Param("action") String action,
      @Param("fromTime") Instant from,
      @Param("toTime") Instant to);
}
