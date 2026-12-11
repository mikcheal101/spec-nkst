package contrib.repository;

import contrib.domain.Contribution;
import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/**
 * Insert-and-read store for contributions.
 * It permits save and read only. It permits no update and no delete.
 * Every scoped query filters by churchId first. Cross-church reads
 * return empty and the controller maps the empty result to 403.
 */
public interface ContributionRepository extends Repository<Contribution, Long> {

  /**
   * Insert one contribution record.
   * @param entity the record to insert, never null
   * @param <entityType> the record type
   * @return the stored record
   */
  <entityType extends Contribution> entityType save(entityType entity);

  /**
   * Find one contribution inside caller church scope.
   * Cross-church access returns empty.
   * @param churchId the owning church identifier, never null
   * @param id the contribution identifier, never null
   * @return the contribution only when the church scope matches
   */
  Optional<Contribution> findByChurchIdAndId(Long churchId, Long id);

  /**
   * Find one contribution by per-church idempotency key.
   * The same key in another church starts a separate submission.
   * Cross-church access returns empty.
   * @param churchId the owning church identifier, never null
   * @param idempotencyKey the per-church submission key, never null
   * @return the contribution only when the church scope matches
   */
  Optional<Contribution> findByChurchIdAndIdempotencyKey(Long churchId, String idempotencyKey);

  /**
   * List contributions inside caller church scope for one category.
   * Church predicate applies before pagination.
   * Cross-church access returns empty.
   * @param churchId the owning church identifier, never null
   * @param categoryId the target category identifier, never null
   * @return the scoped contributions, never null
   */
  List<Contribution> findByChurchIdAndCategoryId(Long churchId, Long categoryId);

  /**
   * List contributions inside caller church scope for one status.
   * Status holds pending, settled, reversed, or failed.
   * Church predicate applies before pagination.
   * Cross-church access returns empty.
   * @param churchId the owning church identifier, never null
   * @param status the contribution status, never null
   * @return the scoped contributions, never null
   */
  List<Contribution> findByChurchIdAndStatus(Long churchId, Contribution.Status status);

  /**
   * List contributions inside caller church scope for one member.
   * Church predicate applies before pagination.
   * Cross-church access returns empty.
   * @param churchId the owning church identifier, never null
   * @param memberId the giving member identifier, never null
   * @return the scoped contributions, never null
   */
  List<Contribution> findByChurchIdAndMemberId(Long churchId, String memberId);

  /**
   * List all contributions inside caller church scope.
   * Church predicate applies before pagination.
   * Cross-church access returns empty.
   * @param churchId the owning church identifier, never null
   * @return the scoped contributions, never null
   */
  List<Contribution> findByChurchId(Long churchId);

  /**
   * Find one contribution by primary key without scope.
   * Service callers prefer the church-scoped variant.
   * @param id the primary key, never null
   * @return the record when present
   */
  Optional<Contribution> findById(Long id);
}
