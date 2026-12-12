package contrib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import contrib.config.ContributionPagingProperties;
import contrib.config.FlywayMigrationConfig;
import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.domain.PaymentReconciliation;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import contrib.repository.PaymentReconciliationRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// Data-layer scope contract: church-first finders, per-church webhook dedupe,
// Long member identity, and the page-max-size cap. Owns the repository surface.
@SpringBootTest(classes = RepositoryScopeTest.DataSlice.class)
@Transactional
@Testcontainers
class RepositoryScopeTest {

  // Minimal data slice: entities, repositories, and Flyway only. Sibling
  // service and controller work never blocks data-layer verification.
  @Configuration
  @EnableAutoConfiguration
  @EntityScan(basePackages = "contrib.domain")
  @EnableJpaRepositories(basePackages = "contrib.repository")
  @Import(FlywayMigrationConfig.class)
  static class DataSlice {
  }

  static final long CHURCH_A = 701L;
  static final long CHURCH_B = 702L;

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contrib_scope_test")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @Autowired
  ContributionRepository contributions;

  @Autowired
  ContributionCategoryRepository categories;

  @Autowired
  PaymentReconciliationRepository reconciliations;

  @PersistenceContext
  EntityManager entities;

  // No repository exposes an unscoped primary-key lookup. Webhook and admin
  // callers must use the church-scoped variants, which map misses to 403.
  @Test
  void noBareIdLookupOnAnyRepository() {
    List<Class<?>> owned = List.of(ContributionRepository.class,
        ContributionCategoryRepository.class, PaymentReconciliationRepository.class,
        contrib.repository.ContributionAuditEventRepository.class);
    for (Class<?> type : owned) {
      for (Method method : type.getDeclaredMethods()) {
        String name = method.getName();
        boolean bare = name.equals("findById") || name.equals("findOneById")
            || name.equals("getById");
        assertTrue(!bare, type.getSimpleName() + " exposes " + name);
      }
    }
  }

  // Every finder filters by church first. Save is the only exempt method,
  // plus findByStatus: the timeout sweep's documented fallback when no
  // church scope is configured (its javadoc restricts it to that use;
  // service callers prefer the church-scoped variant).
  @Test
  void churchIdStaysFirstParameter() {
    List<Class<?>> owned = List.of(ContributionRepository.class,
        ContributionCategoryRepository.class, PaymentReconciliationRepository.class,
        contrib.repository.ContributionAuditEventRepository.class);
    for (Class<?> type : owned) {
      for (Method method : type.getDeclaredMethods()) {
        if (method.getName().equals("save") || Modifier.isStatic(method.getModifiers())) {
          continue;
        }
        if (type == ContributionRepository.class && method.getName().equals("findByStatus")) {
          continue;
        }
        if (type == ContributionCategoryRepository.class
            && method.getName().equals("existsById")) {
          continue;
        }
        assertTrue(method.getParameterCount() > 0, type.getSimpleName());
        assertEquals(Long.class, method.getParameterTypes()[0], method.getName());
        assertEquals("churchId", method.getParameters()[0].getName(), method.getName());
      }
    }
  }

  // Member identity is the Long member id, matching the entity field.
  @Test
  void memberFinderAcceptsLongIds() throws Exception {
    Method finder = ContributionRepository.class.getMethod(
        "findByChurchIdAndMemberId", Long.class, Long.class);
    assertEquals(List.class, finder.getReturnType());
    long category = category(CHURCH_A);
    Contribution gift = gift(CHURCH_A, category, 9001L, "scope-member-" + UUID.randomUUID());
    assertEquals(1, contributions.findByChurchIdAndMemberId(CHURCH_A, 9001L).size());
    assertTrue(contributions.findByChurchIdAndMemberId(CHURCH_A, 9002L).isEmpty());
    assertTrue(contributions.findByChurchIdAndMemberId(CHURCH_B, 9001L).isEmpty());
    assertEquals(gift.getId(), contributions.findByChurchIdAndMemberId(
        CHURCH_A, 9001L).get(0).getId());
  }

  // Cross-church reads return empty; controllers map the miss to 403.
  @Test
  void crossChurchReadsReturnEmpty() {
    long category = category(CHURCH_A);
    Contribution gift = gift(CHURCH_A, category, 9003L, "scope-cross-" + UUID.randomUUID());
    assertTrue(contributions.findByChurchIdAndId(CHURCH_B, gift.getId()).isEmpty());
    assertTrue(contributions.findByChurchIdAndGatewayReference(
        CHURCH_B, gift.getGatewayReference()).isEmpty());
    assertTrue(contributions.findByChurchId(CHURCH_B).isEmpty());
    assertEquals(1, contributions.findByChurchId(CHURCH_A).size());
  }

  // Webhook dedupe is per church: the same gateway pair replays in another
  // church but collides inside the owning church.
  @Test
  void webhookDedupeIsPerChurch() {
    PaymentReconciliation.MatchResult matched = PaymentReconciliation.MatchResult.MATCHED;
    java.time.Instant now = java.time.Instant.now();
    String event = "evt-" + UUID.randomUUID();
    String reference = "ref-" + UUID.randomUUID();
    reconciliations.save(new PaymentReconciliation(CHURCH_A, null, reference,
        event, matched, null, now, now));
    entities.flush();
    reconciliations.save(new PaymentReconciliation(CHURCH_B, null, reference,
        event, matched, null, now, now));
    entities.flush();
    assertTrue(reconciliations.findByChurchIdAndGatewayEventId(CHURCH_A, event).isPresent());
    assertTrue(reconciliations.findByChurchIdAndGatewayEventId(CHURCH_B, event).isPresent());
    PaymentReconciliation clash = new PaymentReconciliation(CHURCH_A, null, reference,
        event, matched, null, now, now);
    assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () -> {
      reconciliations.save(clash);
      entities.flush();
    });
  }

  // List finders expose Pageable overloads capped at contributions.page-max-size.
  @Test
  void pageableOverloadsExist() throws Exception {
    assertPageable("findByChurchId", Long.class);
    assertPageable("findByChurchIdAndCategoryId", Long.class, Long.class);
    assertPageable("findByChurchIdAndStatus", Long.class, Contribution.Status.class);
    assertPageable("findByChurchIdAndMemberId", Long.class, Long.class);
  }

  // The cap floors tiny requests at one row and ceilings huge ones at the max.
  @Test
  void pageSizeCapBothSides() {
    ContributionPagingProperties paging = new ContributionPagingProperties();
    paging.setPageMaxSize(40);
    assertEquals(1, paging.cappedSize(0));
    assertEquals(1, paging.cappedSize(-5));
    assertEquals(7, paging.cappedSize(7));
    assertEquals(40, paging.cappedSize(40));
    assertEquals(40, paging.cappedSize(400));
    Pageable capped = paging.capped(PageRequest.of(2, 400));
    assertEquals(2, capped.getPageNumber());
    assertEquals(40, capped.getPageSize());
    assertEquals(40, paging.capped(Pageable.unpaged()).getPageSize());
    assertThrows(IllegalArgumentException.class, () -> paging.setPageMaxSize(0));
    assertThrows(NullPointerException.class, () -> paging.capped(null));
  }

  private void assertPageable(String name, Class<?>... params) throws Exception {
    Class<?>[] full = Arrays.copyOf(params, params.length + 1);
    full[params.length] = Pageable.class;
    Method finder = ContributionRepository.class.getMethod(name, full);
    assertEquals(Page.class, finder.getReturnType());
  }

  private long category(long church) {
    return categories.save(new ContributionCategory(church, "Tithe-" + UUID.randomUUID(),
        ContributionCategory.CategoryType.TITHE, ContributionCategory.Currency.NGN,
        true, null, null)).getId();
  }

  private Contribution gift(long church, long categoryId, long member, String key) {
    return contributions.save(new Contribution(church, categoryId, member, 5000L,
        Contribution.Currency.NGN, key, "ref-" + UUID.randomUUID()));
  }

  @Test
  void gatewayReferenceFinderContract() throws Exception {
    Method finder = ContributionRepository.class.getMethod(
        "findByChurchIdAndGatewayReference", Long.class, String.class);
    assertEquals(Optional.class, finder.getReturnType());
  }
}
