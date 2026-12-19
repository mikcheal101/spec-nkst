package contrib.repository;

import contrib.domain.Contribution;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

/**
 * Insert-and-read store for contributions.
 * It permits save and read only. It permits no update and no delete.
 * Every scoped query filters by churchId first. Cross-church reads
 * return empty and the controller maps the empty result to 403.
 * Pageable overloads exist for every list finder. Callers cap the
 * page through ContributionPagingProperties before querying.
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
   * Find one contribution by member-scoped idempotency key.
   * The same key for another member or church starts a separate submission.
   * Cross-member and cross-church access return empty.
   * @param churchId the owning church identifier, never null
   * @param memberId the giving member identifier, never null
   * @param idempotencyKey the per-member submission key, never null
   * @return the contribution only when church and member scope match
   */
  Optional<Contribution> findByChurchIdAndMemberIdAndIdempotencyKey(
      Long churchId, Long memberId, String idempotencyKey);

  /**
   * Find one contribution by per-church gateway reference.
   * The webhook worker uses it to attach callbacks to the gift.
   * Cross-church access returns empty.
   * @param churchId the owning church identifier, never null
   * @param gatewayReference the gateway payment reference, never null
   * @return the contribution only when the church scope matches
   */
  Optional<Contribution> findByChurchIdAndGatewayReference(Long churchId, String gatewayReference);

  /**
   * List contributions inside caller church scope for one category.
   * @param churchId the owning church identifier, never null
   * @param categoryId the target category identifier, never null
   * @return the scoped contributions, never null
   */
  List<Contribution> findByChurchIdAndCategoryId(Long churchId, Long categoryId);

  /**
   * Page contributions inside caller church scope for one category.
   * @param churchId the owning church identifier, never null
   * @param categoryId the target category identifier, never null
   * @param pageable the capped page request, never null
   * @return the scoped page, never null
   */
  Page<Contribution> findByChurchIdAndCategoryId(Long churchId, Long categoryId, Pageable pageable);

  /**
   * List contributions inside caller church scope for one status.
   * @param churchId the owning church identifier, never null
   * @param status the contribution status, never null
   * @return the scoped contributions, never null
   */
  List<Contribution> findByChurchIdAndStatus(Long churchId, Contribution.Status status);

  /**
   * Page contributions inside caller church scope for one status.
   * @param churchId the owning church identifier, never null
   * @param status the contribution status, never null
   * @param pageable the capped page request, never null
   * @return the scoped page, never null
   */
  Page<Contribution> findByChurchIdAndStatus(
      Long churchId, Contribution.Status status, Pageable pageable);

  /**
   * List contributions inside caller church scope for one member.
   * @param churchId the owning church identifier, never null
   * @param memberId the giving member identifier, never null
   * @return the scoped contributions, never null
   */
  List<Contribution> findByChurchIdAndMemberId(Long churchId, Long memberId);

  /**
   * Page contributions inside caller church scope for one member.
   * @param churchId the owning church identifier, never null
   * @param memberId the giving member identifier, never null
   * @param pageable the capped page request, never null
   * @return the scoped page, never null
   */
  Page<Contribution> findByChurchIdAndMemberId(
      Long churchId, Long memberId, Pageable pageable);

  /**
   * List all contributions inside caller church scope.
   * @param churchId the owning church identifier, never null
   * @return the scoped contributions, never null
   */
  List<Contribution> findByChurchId(Long churchId);

  /**
   * Page all contributions inside caller church scope.
   * @param churchId the owning church identifier, never null
   * @param pageable the capped page request, never null
   * @return the scoped page, never null
   */
  Page<Contribution> findByChurchId(Long churchId, Pageable pageable);

  /**
   * List every pending contribution across all churches for the timeout sweep.
   * Service callers prefer the church-scoped variant; the sweep uses this only
   * when no church scope is configured, and every row still fails in its own
   * church scope via its stored church identifier.
   * @param status the contribution status, never null
   * @return the pending contributions, never null
   */
  List<Contribution> findByStatus(Contribution.Status status);
}
