package contrib.service;

import contrib.config.ErrorHandler;
import contrib.config.ExceptionScrubber;
import contrib.domain.Contribution;
import contrib.repository.ContributionRepository;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Per-church idempotency guard for contribution submissions (FR-006).
 *
 * <p>Keys are scoped by church: the same key in another church is a
 * separate submission because every lookup filters by churchId first.
 * A repeat with the same payload returns the original record. A repeat
 * with a different payload throws the coded 409 conflict. No log line
 * carries key or payload values, only codes and correlation.
 */
@Service
public class IdempotencyService {

  private static final Logger LOG = LoggerFactory.getLogger(IdempotencyService.class);

  private final ContributionRepository repository;

  public IdempotencyService(ContributionRepository repository) {
    this.repository = Objects.requireNonNull(repository, "repository");
  }

  /** Incoming submission payload compared against the stored record. */
  public record Attempt(
      Long categoryId,
      Long memberId,
      Long amountMinor,
      Contribution.Currency currency,
      String gatewayReference) {
    public Attempt {
      Objects.requireNonNull(categoryId, "categoryId");
      Objects.requireNonNull(memberId, "memberId");
      Objects.requireNonNull(amountMinor, "amountMinor");
      Objects.requireNonNull(currency, "currency");
    }
  }
  /**
   * Finds the stored submission for one church and key.
   *
   * @param churchId owning church, never null
   * @param idempotencyKey per-church submission key, never null
   * @return the record only when the church scope matches
   */
  public Optional<Contribution> findExisting(Long churchId, String idempotencyKey) {
    Objects.requireNonNull(churchId, "churchId");
    Objects.requireNonNull(idempotencyKey, "idempotencyKey");
    return repository.findByChurchIdAndIdempotencyKey(churchId, idempotencyKey);
  }

  /**
   * Returns the original record on same-payload replay, empty when absent.
   *
   * @param churchId owning church, never null
   * @param idempotencyKey per-church submission key, never null
   * @param attempt incoming payload, never null
   * @param correlationId caller correlation, sanitized before logging
   * @return the original record, or empty when this church has no such key
   * @throws ErrorHandler.ReferenceConflictException when payload differs
   */
  public Optional<Contribution> replayOrThrow(
      Long churchId, String idempotencyKey, Attempt attempt, String correlationId) {
    Objects.requireNonNull(churchId, "churchId");
    Objects.requireNonNull(idempotencyKey, "idempotencyKey");
    Objects.requireNonNull(attempt, "attempt");
    Optional<Contribution> existing =
        repository.findByChurchIdAndIdempotencyKey(churchId, idempotencyKey);
    if (existing.isEmpty()) {
      return Optional.empty();
    }
    String safe = ExceptionScrubber.safeCorrelationId(correlationId);
    if (samePayload(existing.get(), attempt)) {
      LOG.info("code=IDEMPOTENT_REPLAY correlation={}", safe);
      return existing;
    }
    LOG.warn("code=REFERENCE_CONFLICT correlation={}", safe);
    throw new ErrorHandler.ReferenceConflictException();
  }

  /**
   * Reports true when the stored record matches the incoming payload.
   * Status is excluded: a replay after settlement still matches. The
   * server-generated gateway reference is excluded too: it is assigned
   * after the key claim, so concurrent claims must compare only the
   * caller-supplied fields or every race would look like a conflict.
   */
  private boolean samePayload(Contribution existing, Attempt attempt) {
    return Objects.equals(existing.getCategoryId(), attempt.categoryId())
        && Objects.equals(existing.getMemberId(), attempt.memberId())
        && Objects.equals(existing.getAmountMinor(), attempt.amountMinor())
        && Objects.equals(existing.getCurrency(), attempt.currency());
  }
}
