package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import contrib.domain.Contribution;
import contrib.repository.ContributionRepository;
import contrib.service.SettlementTimeoutService;
import contrib.service.VirtualAccountService;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// Pending-settlement timeout rules (US4, FR-010). Mockito only, no Spring.
class SettlementTimeoutServiceTest {

  private ContributionRepository repository;

  private VirtualAccountService accounts;

  private SettlementTimeoutService service;

  @BeforeEach
  void setUp() {
    repository = mock(ContributionRepository.class);
    accounts = mock(VirtualAccountService.class);
    service = new SettlementTimeoutService(repository, List.of(7L, 8L), accounts);
  }

  @Test
  void constructor_rejectsNulls() {
    assertThrows(NullPointerException.class, () -> new SettlementTimeoutService(null, accounts));
    assertThrows(NullPointerException.class,
        () -> new SettlementTimeoutService(repository, null));
    assertThrows(NullPointerException.class,
        () -> new SettlementTimeoutService(repository, List.of(), null));
    assertThrows(NullPointerException.class,
        () -> new SettlementTimeoutService(null, List.of(), accounts, true));
    assertThrows(NullPointerException.class,
        () -> new SettlementTimeoutService(repository, null, accounts, true));
  }

  @Test
  void expireIfStale_lockRaceIsRetryable() {
    Contribution stale = mock(Contribution.class);
    when(stale.getStatus()).thenReturn(Contribution.Status.PENDING);
    when(stale.getCreatedAt()).thenReturn(Instant.now().minus(Duration.ofHours(25)));
    when(stale.getChurchId()).thenReturn(7L);
    doThrow(new org.springframework.orm.ObjectOptimisticLockingFailureException(
        Contribution.class, 11L)).when(repository).save(stale);

    assertThrows(contrib.config.ErrorHandler.RetryableFaultException.class,
        () -> service.expireIfStale(stale, Instant.now()));
    verify(accounts, never()).release(any());
  }

  @Test
  void isExpired_boundaryIsInclusive() {
    Instant created = Instant.parse("2026-12-09T10:00:00Z");

    assertTrue(SettlementTimeoutService.isExpired(created, created.plus(Duration.ofHours(24))));
    assertTrue(SettlementTimeoutService.isExpired(created, created.plus(Duration.ofHours(30))));
    assertFalse(SettlementTimeoutService.isExpired(created, created.plus(Duration.ofHours(23))));
    assertFalse(SettlementTimeoutService.isExpired(created, created.plus(Duration.ofMinutes(1))));
  }

  @Test
  void isExpired_rejectsNulls() {
    assertThrows(NullPointerException.class,
        () -> SettlementTimeoutService.isExpired(null, Instant.now()));
    assertThrows(NullPointerException.class,
        () -> SettlementTimeoutService.isExpired(Instant.now(), null));
  }

  @Test
  void expireIfStale_nonPendingStaysUntouched() {
    Contribution settled = pending();
    settled.transitionTo(Contribution.Status.SETTLED);

    assertFalse(service.expireIfStale(settled, settled.getCreatedAt().plus(Duration.ofHours(25))));
    verify(repository, never()).save(any());
  }

  @Test
  void expireIfStale_missingCreatedAtStaysPending() {
    Contribution contribution = mock(Contribution.class);
    when(contribution.getStatus()).thenReturn(Contribution.Status.PENDING);
    when(contribution.getCreatedAt()).thenReturn(null);

    assertFalse(service.expireIfStale(contribution, Instant.now()));
    verify(repository, never()).save(any());
  }

  @Test
  void expireIfStale_freshPendingStaysPending() {
    Contribution fresh = pending();

    assertFalse(service.expireIfStale(fresh, fresh.getCreatedAt().plus(Duration.ofHours(1))));
    assertEquals(Contribution.Status.PENDING, fresh.getStatus());
    verify(repository, never()).save(any());
  }

  @Test
  void expireIfStale_stalePendingFailsSavesAndReleasesAccount() {
    Contribution stale = pending();

    assertTrue(service.expireIfStale(stale, stale.getCreatedAt().plus(Duration.ofHours(25))));
    assertEquals(Contribution.Status.FAILED, stale.getStatus());
    verify(repository).save(stale);
    verify(accounts).release("ref-001");
  }

  @Test
  void expireIfStale_repeatedSweepReleasesAccountOnce() {
    Contribution stale = pending();
    Instant now = stale.getCreatedAt().plus(Duration.ofHours(25));

    assertTrue(service.expireIfStale(stale, now));
    assertFalse(service.expireIfStale(stale, now));

    verify(accounts).release("ref-001");
  }

  @Test
  void expireIfStale_releaseFaultStillFailsAndSaves() {
    Contribution stale = pending();
    VirtualAccountService failing = new VirtualAccountService(
        (churchId, contributionId, amountMinor, currency, reference) -> null) {
      @Override
      public void deactivate(String reference) {
        throw new IllegalStateException("gateway down");
      }
    };
    SettlementTimeoutService resilient =
        new SettlementTimeoutService(repository, List.of(7L), failing);

    assertTrue(resilient.expireIfStale(stale,
        stale.getCreatedAt().plus(Duration.ofHours(25))));
    assertEquals(Contribution.Status.FAILED, stale.getStatus());
    verify(repository).save(stale);
  }

  @Test
  void expireIfStale_rejectsNulls() {
    assertThrows(NullPointerException.class,
        () -> service.expireIfStale(null, Instant.now()));
    assertThrows(NullPointerException.class,
        () -> service.expireIfStale(pending(), null));
  }

  @Test
  void expireStale_handlesNullAndEmptyCandidates() {
    assertEquals(0, service.expireStale(null, Instant.now()));
    assertEquals(0, service.expireStale(List.of(), Instant.now()));
  }

  @Test
  void expireStale_countsOnlyStalePending() {
    Instant now = Instant.now();
    Contribution stale = mock(Contribution.class);
    when(stale.getStatus()).thenReturn(Contribution.Status.PENDING);
    when(stale.getCreatedAt()).thenReturn(now.minus(Duration.ofHours(25)));
    Contribution fresh = pending();
    Contribution settled = pending();
    settled.transitionTo(Contribution.Status.SETTLED);

    int expired = service.expireStale(Arrays.asList(stale, null, fresh, settled), now);

    assertEquals(1, expired);
    verify(repository).save(stale);
  }

  @Test
  void expireStale_rejectsNullNow() {
    assertThrows(NullPointerException.class, () -> service.expireStale(List.of(), null));
  }

  @Test
  void sweepChurch_sweepsScopedPending() {
    Instant now = Instant.now();
    Contribution stale = mock(Contribution.class);
    when(stale.getStatus()).thenReturn(Contribution.Status.PENDING);
    when(stale.getCreatedAt()).thenReturn(now.minus(Duration.ofHours(25)));
    when(stale.getGatewayReference()).thenReturn("ref-007");
    when(repository.findByChurchIdAndStatus(7L, Contribution.Status.PENDING))
        .thenReturn(List.of(stale));

    assertEquals(1, service.sweepChurch(7L, now));
    verify(repository).save(stale);
    verify(accounts).release("ref-007");
  }

  @Test
  void sweepChurch_usesCurrentClock() {
    Contribution stale = mock(Contribution.class);
    when(stale.getStatus()).thenReturn(Contribution.Status.PENDING);
    when(stale.getCreatedAt()).thenReturn(Instant.now().minus(Duration.ofHours(25)));
    when(repository.findByChurchIdAndStatus(7L, Contribution.Status.PENDING))
        .thenReturn(List.of(stale));

    assertEquals(1, service.sweepChurch(7L));
    verify(repository).save(stale);
  }

  @Test
  void sweepChurch_rejectsNulls() {
    assertThrows(NullPointerException.class, () -> service.sweepChurch(null, Instant.now()));
    assertThrows(NullPointerException.class, () -> service.sweepChurch(7L, null));
    assertThrows(NullPointerException.class, () -> service.sweepChurch(null));
  }

  @Test
  void sweepExpiredPending_sweepsEveryConfiguredChurch() {
    Contribution stale = mock(Contribution.class);
    when(stale.getStatus()).thenReturn(Contribution.Status.PENDING);
    when(stale.getCreatedAt()).thenReturn(Instant.now().minus(Duration.ofHours(25)));
    when(repository.findByChurchIdAndStatus(7L, Contribution.Status.PENDING))
        .thenReturn(List.of(stale));
    when(repository.findByChurchIdAndStatus(8L, Contribution.Status.PENDING))
        .thenReturn(List.of());

    service.sweepExpiredPending();

    verify(repository).findByChurchIdAndStatus(7L, Contribution.Status.PENDING);
    verify(repository).findByChurchIdAndStatus(8L, Contribution.Status.PENDING);
    verify(repository).save(stale);
  }

  @Test
  void sweepExpiredPending_noScopesSweepsAllPendingAcrossScopes() {
    Contribution stale = mock(Contribution.class);
    when(stale.getStatus()).thenReturn(Contribution.Status.PENDING);
    when(stale.getCreatedAt()).thenReturn(Instant.now().minus(Duration.ofHours(25)));
    when(stale.getGatewayReference()).thenReturn("ref-007");
    when(repository.findByStatus(Contribution.Status.PENDING)).thenReturn(List.of(stale));

    new SettlementTimeoutService(repository, List.of(), accounts).sweepExpiredPending();

    verify(repository).findByStatus(Contribution.Status.PENDING);
    verify(repository).save(stale);
    verify(accounts).release("ref-007");
  }

  @Test
  void sweepExpiredPending_emptyAcrossScopesDoesNothing() {
    when(repository.findByStatus(Contribution.Status.PENDING)).thenReturn(List.of());

    new SettlementTimeoutService(repository, List.of(), accounts).sweepExpiredPending();

    verify(repository).findByStatus(Contribution.Status.PENDING);
    verify(repository, never()).save(any());
  }

  @Test
  void sweepExpiredPending_disabledWarnsLoudlyAndSkips() {
    Contribution stale = mock(Contribution.class);
    when(stale.getStatus()).thenReturn(Contribution.Status.PENDING);
    when(stale.getCreatedAt()).thenReturn(Instant.now().minus(Duration.ofHours(25)));
    when(repository.findByStatus(Contribution.Status.PENDING)).thenReturn(List.of(stale));

    new SettlementTimeoutService(repository, List.of(), accounts, false).sweepExpiredPending();

    verifyNoInteractions(repository);
    verifyNoInteractions(accounts);
  }

  @Test
  void sweepExpiredPending_twentyFiveHourOldPendingFailsAndReleases() {
    Contribution stale = pending();
    when(repository.findByStatus(Contribution.Status.PENDING)).thenReturn(List.of(stale));

    new SettlementTimeoutService(repository, List.of(), accounts)
        .sweepExpiredPendingAt(stale.getCreatedAt().plus(Duration.ofHours(25)));

    assertEquals(Contribution.Status.FAILED, stale.getStatus());
    verify(repository).save(stale);
    verify(accounts).release("ref-001");
  }

  private Contribution pending() {
    return new Contribution(7L, 3L, 9L, 5000L,
        Contribution.Currency.NGN, "key-" + System.nanoTime(), "ref-001");
  }
}
