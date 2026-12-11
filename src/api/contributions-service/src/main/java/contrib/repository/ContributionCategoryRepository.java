package contrib.repository;

import contrib.domain.ContributionCategory;
import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/**
 * Insert-and-read store for contribution categories.
 * It permits save and read only. It permits no update and no delete.
 * Every scoped query filters by churchId first. Cross-church reads
 * return empty and the controller maps the empty result to 403.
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
   * List categories inside caller church scope filtered by active flag.
   * Church predicate applies before pagination. Member discovery
   * passes true. Cross-church access returns empty.
   * @param churchId the owning church identifier, never null
   * @param active the active flag filter
   * @return the scoped categories, never null
   */
  List<ContributionCategory> findByChurchIdAndActive(Long churchId, boolean active);

  /**
   * List all categories inside caller church scope.
   * Church predicate applies before pagination.
   * Cross-church access returns empty.
   * @param churchId the owning church identifier, never null
   * @return the scoped categories, never null
   */
  List<ContributionCategory> findByChurchId(Long churchId);

  /**
   * Find one category by primary key without scope.
   * Service callers prefer the church-scoped variant.
   * @param id the primary key, never null
   * @return the record when present
   */
  Optional<ContributionCategory> findById(Long id);
}
