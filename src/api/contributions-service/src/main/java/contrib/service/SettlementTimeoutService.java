package contrib.service;

import contrib.domain.Contribution;
import contrib.repository.ContributionRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Pending-settlement timeout to failed (US4, FR-010).
 *
 * <p>A pending contribution without gateway confirmation for 24 hours
 * becomes failed. The member retries with a NEW attempt: a failed
 * record never re-settles and never moves to settled, so a retry
 * always inserts a fresh pending record under a new idempotency key.
 *
 * <p>Scheduling mirrors the ledger integrity verifier: the application
 * enables scheduling once, and this service runs the periodic sweep.
 * No log line carries amounts, references, keys, or member identity.
 */
@Service
public class SettlementTimeoutService {

  /** Pending window before a record without confirmation fails. */
  public static final Duration PENDING_TIMEOUT = Duration.ofHours(24);

  private static final Logger LOG =
      LoggerFactory.getLogger(SettlementTimeoutService.class);

  private final ContributionRepository repository;
  private final VirtualAccountService accounts;
  private final List<Long> churchIds;

  /** Spring wiring: repository plus dedicated-account release. */
  @Autowired
  public SettlementTimeoutService(
      ContributionRepository repository, VirtualAccountService accounts) {
    this(repository, List.of(), accounts);
  }

  /**
   * Builds the service with an explicit sweep fan-out scope.
   * Every repository read stays church-scoped: cross-church rows
   * never load, so one church sweep never fails another church.
   */
  public SettlementTimeoutService(
      ContributionRepository repository, List<Long> churchIds,
      VirtualAccountService accounts) {
    this.repository = Objects.requireNonNull(repository, "repository");
    this.churchIds =
        List.copyOf(Objects.requireNonNull(churchIds, "churchIds"));
    this.accounts = Objects.requireNonNull(accounts, "accounts");
  }

  /** Reports true when createdAt is at least 24 hours before now. */
  public static boolean isExpired(Instant createdAt, Instant now) {
    Objects.requireNonNull(createdAt, "createdAt");
    Objects.requireNonNull(now, "now");
    return !createdAt.plus(PENDING_TIMEOUT).isAfter(now);
  }

  /**
   * Fails one stale pending record.
   * Returns true only on the PENDING to FAILED move. Settled,
   * reversed, and failed records stay untouched: failed never
   * transitions to settled, enforced here and by the domain.
   */
  public boolean expireIfStale(Contribution contribution, Instant now) {
    Objects.requireNonNull(contribution, "contribution");
    Objects.requireNonNull(now, "now");
    if (contribution.getStatus() != Contribution.Status.PENDING) {
      return false;
    }
    if (contribution.getCreatedAt() == null
        || !isExpired(contribution.getCreatedAt(), now)) {
      return false;
    }
    contribution.transitionTo(Contribution.Status.FAILED);
    repository.save(contribution);
    accounts.release(contribution.getGatewayReference());
    LOG.info("SETTLEMENT_TIMEOUT churchId={} contributionId={}",
        contribution.getChurchId(), contribution.getId());
    return true;
  }

  /** Fails every stale pending in candidates. Returns newly-failed count. */
  public int expireStale(List<Contribution> candidates, Instant now) {
    Objects.requireNonNull(now, "now");
    if (candidates == null || candidates.isEmpty()) {
      return 0;
    }
    int expired = 0;
    for (Contribution candidate : candidates) {
      if (candidate != null && expireIfStale(candidate, now)) {
        expired++;
      }
    }
    return expired;
  }

  /** Sweeps one church scope. Returns the newly-failed count. */
  public int sweepChurch(Long churchId, Instant now) {
    Objects.requireNonNull(churchId, "churchId");
    Objects.requireNonNull(now, "now");
    List<Contribution> pending = new ArrayList<>(repository
        .findByChurchIdAndStatus(churchId, Contribution.Status.PENDING));
    int expired = expireStale(pending, now);
    LOG.info("SETTLEMENT_SWEEP churchId={} expired={}", churchId, expired);
    return expired;
  }

  /** Sweeps one church scope against the current clock. */
  public int sweepChurch(Long churchId) {
    Objects.requireNonNull(churchId, "churchId");
    return sweepChurch(churchId, Instant.now());
  }

  /** Periodic sweep over configured church scopes. Hourly by default. */
  @Scheduled(fixedDelayString =
      "${contributions.settlement-timeout.sweep-delay-ms:3600000}")
  public void sweepExpiredPending() {
    Instant now = Instant.now();
    for (Long churchId : churchIds) {
      sweepChurch(churchId, now);
    }
  }
}
