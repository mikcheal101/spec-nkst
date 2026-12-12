package contrib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import contrib.config.FlywayMigrationConfig;
import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import java.lang.reflect.Method;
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
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// Gateway reference contract: the webhook worker attaches the reference
// through charset-checked attachGatewayReference, then re-reads the row
// through findByChurchIdAndGatewayReference. No generic setter exists.
@SpringBootTest(classes = ContributionGatewayReferenceTest.DataSlice.class)
@Transactional
@Testcontainers
class ContributionGatewayReferenceTest {

  // Minimal data slice: entities, repositories, and Flyway only. Sibling
  // service and controller work never blocks data-layer verification.
  @Configuration
  @EnableAutoConfiguration
  @EntityScan(basePackages = "contrib.domain")
  @EnableJpaRepositories(basePackages = "contrib.repository")
  @Import(FlywayMigrationConfig.class)
  static class DataSlice {
  }

  static final long CHURCH = 704L;
  static final long OTHER = 705L;

  @Container
  @ServiceConnection
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contrib_gwref_test")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @Autowired
  ContributionRepository contributions;

  @Autowired
  ContributionCategoryRepository categories;

  // Letters, digits, dot, hyphen, and equals, one to 128 characters.
  @Test
  void attachAcceptsValidCharset() {
    assertEquals("ref-1", attached("ref-1").getGatewayReference());
    assertEquals("PAY-2024.001=STABLE-9.A",
        attached("PAY-2024.001=STABLE-9.A").getGatewayReference());
    assertEquals("a", attached("a").getGatewayReference());
    assertEquals(128, attached("x".repeat(128)).getGatewayReference().length());
  }

  // Null, blank, overlong, and out-of-charset values fail closed.
  @Test
  void attachRejectsBadReferences() {
    assertThrows(NullPointerException.class, () -> gift().attachGatewayReference(null));
    for (String bad : new String[] {"", "has space", "under_score", "semi;colon",
        "slash/ref", "r\u00e9f", "x".repeat(129)}) {
      assertThrows(IllegalArgumentException.class, () -> gift().attachGatewayReference(bad),
          bad);
    }
  }

  // Only the checked attach path mutates the reference; no raw setter ships.
  @Test
  void noGenericSetterExposed() {
    for (Method method : Contribution.class.getDeclaredMethods()) {
      assertTrue(!method.getName().equals("setGatewayReference"), "raw setter present");
    }
  }

  // Webhook worker round trip: attach, persist, then re-read scoped by church.
  @Test
  void finderContractRoundTrip() {
    Contribution gift = gift();
    String reference = "hook-" + UUID.randomUUID();
    gift.attachGatewayReference(reference);
    Contribution saved = contributions.save(gift);
    Optional<Contribution> found =
        contributions.findByChurchIdAndGatewayReference(CHURCH, reference);
    assertTrue(found.isPresent());
    assertEquals(saved.getId(), found.get().getId());
    assertTrue(contributions.findByChurchIdAndGatewayReference(OTHER, reference).isEmpty());
    assertTrue(contributions.findByChurchIdAndGatewayReference(
        CHURCH, "missing-" + UUID.randomUUID()).isEmpty());
  }

  private Contribution attached(String reference) {
    Contribution gift = gift();
    gift.attachGatewayReference(reference);
    return gift;
  }

  private Contribution gift() {
    long category = categories.save(new ContributionCategory(CHURCH,
        "Tithe-" + UUID.randomUUID(), ContributionCategory.CategoryType.TITHE,
        ContributionCategory.Currency.NGN, true, null, null)).getId();
    return new Contribution(CHURCH, category, 9043L, 5000L, Contribution.Currency.NGN,
        "key-" + UUID.randomUUID(), null);
  }
}
