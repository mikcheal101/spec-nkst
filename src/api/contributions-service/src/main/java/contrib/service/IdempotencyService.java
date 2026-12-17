package contrib.service;

import contrib.config.ErrorHandler;
import contrib.config.ExceptionScrubber;
import contrib.domain.Contribution;
import contrib.repository.ContributionRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Per-member idempotency guard for contribution submissions (FR-022, D8).
 *
 * <p>Keys are scoped by church and member: the same key from another member
 * or another church is a separate submission because every lookup filters
 * both first. A repeat with the same payload returns the original record.
 * A repeat with a different payload throws the coded 409 conflict. A key
 * stays active until its intent reaches a final state, then 24 more hours
 * for late webhooks. No log line carries key or payload values, only codes
 * and correlation.
 */
@Service
public class IdempotencyService {

  /** Final-state keys are retained this long for late webhooks (D8). */
  public static final Duration FINAL_STATE_RETENTION = Duration.ofHours(24);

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
   * Finds the stored submission for one church, member, and key.
   *
   * @param churchId owning church, never null
   * @param memberId giving member, never null
   * @param idempotencyKey per-member submission key, never null
   * @return the record only when church and member scope match
   */
  public Optional<Contribution> findExisting(Long churchId, Long memberId,
      String idempotencyKey) {
    Objects.requireNonNull(churchId, "churchId");
    Objects.requireNonNull(memberId, "memberId");
    Objects.requireNonNull(idempotencyKey, "idempotencyKey");
    return repository.findByChurchIdAndMemberIdAndIdempotencyKey(
        churchId, memberId, idempotencyKey);
  }

  /**
   * Returns the original record on same-payload replay, empty when absent.
   *
   * @param churchId owning church, never null
   * @param idempotencyKey per-member submission key, never null
   * @param attempt incoming payload, never null
   * @param correlationId caller correlation, sanitized before logging
   * @return the original record, or empty when this member has no such key
   * @throws ErrorHandler.ReferenceConflictException when payload differs
   */
  public Optional<Contribution> replayOrThrow(
      Long churchId, String idempotencyKey, Attempt attempt, String correlationId) {
    Objects.requireNonNull(churchId, "churchId");
    Objects.requireNonNull(idempotencyKey, "idempotencyKey");
    Objects.requireNonNull(attempt, "attempt");
    Optional<Contribution> existing = repository.findByChurchIdAndMemberIdAndIdempotencyKey(
        churchId, attempt.memberId(), idempotencyKey);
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
   * Reports the instant after which one key may be retired.
   *
   * <p>A pending intent is never retirable by age: it keeps its key until a
   * final state, then 24 more hours for late webhooks. The cleanup job that
   * removes retired rows is not wired yet, and lookups never expire, so this
   * policy seam is the whole retention contract for now.
   *
   * @param contribution the stored intent, never null
   * @return the retirement instant, or empty while the intent is pending
   */
  public Optional<Instant> retirableAt(Contribution contribution) {
    Objects.requireNonNull(contribution, "contribution");
    if (contribution.getStatus() == Contribution.Status.PENDING) {
      return Optional.empty();
    }
    return Optional.of(contribution.getUpdatedAt().plus(FINAL_STATE_RETENTION));
  }

  /**
   * Reports true when a final-state key outlived its 24-hour retention.
   *
   * @param contribution the stored intent, never null
   * @param now the clock reading, never null
   * @return true only for a final state at or after its retirement instant
   */
  public boolean mayRetire(Contribution contribution, Instant now) {
    Objects.requireNonNull(now, "now");
    return retirableAt(contribution)
        .filter(deadline -> !now.isBefore(deadline))
        .isPresent();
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
