package contrib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import contrib.config.FlywayMigrationConfig;
import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// Optimistic locking on contributions: the @Version column rejects stale
// writes so concurrent settles fail closed for callers to catch and retry.
@SpringBootTest(classes = ContributionConcurrentTransitionTest.DataSlice.class)
@Transactional
@Testcontainers
class ContributionConcurrentTransitionTest {

  // Minimal data slice: entities, repositories, and Flyway only. Sibling
  // service and controller work never blocks data-layer verification.
  @Configuration
  @EnableAutoConfiguration
  @EntityScan(basePackages = "contrib.domain")
  @EnableJpaRepositories(basePackages = "contrib.repository")
  @Import(FlywayMigrationConfig.class)
  static class DataSlice {
  }

  static final long CHURCH = 703L;

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contrib_concurrent_test")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @Autowired
  ContributionRepository contributions;

  @Autowired
  ContributionCategoryRepository categories;

  @PersistenceContext
  EntityManager entities;

  // The version starts at zero and increments once per committed update.
  @Test
  void versionStartsAtZeroThenIncrements() {
    Contribution saved = contributions.save(gift());
    entities.flush();
    assertEquals(0L, saved.getVersion());
    saved.transitionTo(Contribution.Status.SETTLED);
    contributions.save(saved);
    entities.flush();
    assertEquals(1L, saved.getVersion());
  }

  // Two copies race: the first settle wins, the stale copy fails closed.
  // Spring Data translates the stale merge to
  // ObjectOptimisticLockingFailureException on save; callers catch that
  // type and re-read before retrying.
  @Test
  void staleWriteFailsWithOptimisticLock() {
    Contribution saved = contributions.save(gift());
    entities.flush();
    entities.clear();
    Contribution first = scoped(saved.getId());
    entities.clear();
    Contribution second = scoped(saved.getId());
    entities.clear();
    first.transitionTo(Contribution.Status.SETTLED);
    contributions.save(first);
    entities.flush();
    second.transitionTo(Contribution.Status.FAILED);
    assertThrows(ObjectOptimisticLockingFailureException.class,
        () -> contributions.save(second));
  }

  // Forward-only lifecycle, both directions of every branch.
  @Test
  void forwardOnlyMatrixBothSides() {
    Contribution pending = gift();
    assertTrue(pending.canTransitionTo(Contribution.Status.SETTLED));
    assertTrue(pending.canTransitionTo(Contribution.Status.FAILED));
    assertFalse(pending.canTransitionTo(Contribution.Status.PENDING));
    assertFalse(pending.canTransitionTo(Contribution.Status.REVERSED));
    assertThrows(IllegalStateException.class,
        () -> gift().transitionTo(Contribution.Status.REVERSED));

    Contribution settled = gift();
    settled.transitionTo(Contribution.Status.SETTLED);
    assertTrue(settled.canTransitionTo(Contribution.Status.REVERSED));
    assertFalse(settled.canTransitionTo(Contribution.Status.SETTLED));
    assertFalse(settled.canTransitionTo(Contribution.Status.FAILED));
    assertFalse(settled.canTransitionTo(Contribution.Status.PENDING));

    Contribution failed = gift();
    failed.transitionTo(Contribution.Status.FAILED);
    assertFalse(failed.canTransitionTo(Contribution.Status.SETTLED));
    assertFalse(failed.canTransitionTo(Contribution.Status.REVERSED));

    Contribution reversed = gift();
    reversed.transitionTo(Contribution.Status.SETTLED);
    reversed.transitionTo(Contribution.Status.REVERSED);
    assertFalse(reversed.canTransitionTo(Contribution.Status.SETTLED));
    assertFalse(reversed.canTransitionTo(Contribution.Status.REVERSED));
    assertThrows(NullPointerException.class, () -> gift().canTransitionTo(null));
  }

  private Contribution scoped(Long id) {
    Optional<Contribution> found = contributions.findByChurchIdAndId(CHURCH, id);
    assertTrue(found.isPresent());
    return found.get();
  }

  private Contribution gift() {
    long category = categories.save(new ContributionCategory(CHURCH,
        "Tithe-" + UUID.randomUUID(), ContributionCategory.CategoryType.TITHE,
        ContributionCategory.Currency.NGN, true, null, null)).getId();
    return new Contribution(CHURCH, category, 9042L, 5000L, Contribution.Currency.NGN,
        "key-" + UUID.randomUUID(), "ref-" + UUID.randomUUID());
  }
}
