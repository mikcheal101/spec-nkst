package contrib.repository;

import contrib.domain.ContributionCategory;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

/**
 * Insert-and-read store for contribution categories.
 * It permits save and read only. It permits no update and no delete.
 * Every scoped query filters by churchId first. Cross-church reads
 * return empty and the controller maps the empty result to 403.
 * Pageable overloads exist for every list finder. Callers cap the
 * page through ContributionPagingProperties before querying.
 */
public interface ContributionCategoryRepository
    extends Repository<ContributionCategory, Long> {

  /**
   * Insert one category record.
   * @param entity the record to insert, never null
   * @param <entityType> the record type
   * @return the stored record
   */
  <entityType extends ContributionCategory> entityType save(entityType entity);

  /**
   * Find one category inside caller church scope.
   * Cross-church access returns empty.
   * @param churchId the owning church identifier, never null
   * @param id the category identifier, never null
   * @return the category only when the church scope matches
   */
  Optional<ContributionCategory> findByChurchIdAndId(Long churchId, Long id);

  /**
   * Reports whether a category id exists in any church.
   * Used only to split a scoped miss into 403 (foreign exists)
   * versus 404 (nowhere exists). Returns no data.
   * @param id the category identifier, never null
   * @return true when the id exists in any church
   */
  boolean existsById(Long id);

  /**
   * List categories inside caller church scope filtered by active flag.
   * @param churchId the owning church identifier, never null
   * @param active the active flag filter
   * @return the scoped categories, never null
   */
  List<ContributionCategory> findByChurchIdAndActive(Long churchId, boolean active);

  /**
   * Page categories inside caller church scope filtered by active flag.
   * @param churchId the owning church identifier, never null
   * @param active the active flag filter
   * @param pageable the capped page request, never null
   * @return the scoped page, never null
   */
  Page<ContributionCategory> findByChurchIdAndActive(
      Long churchId, boolean active, Pageable pageable);

  /**
   * List all categories inside caller church scope.
   * @param churchId the owning church identifier, never null
   * @return the scoped categories, never null
   */
  List<ContributionCategory> findByChurchId(Long churchId);

  /**
   * Page all categories inside caller church scope.
   * @param churchId the owning church identifier, never null
   * @param pageable the capped page request, never null
   * @return the scoped page, never null
   */
  Page<ContributionCategory> findByChurchId(Long churchId, Pageable pageable);
}
