package ledger.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.persistence.EntityManagerFactory;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import ledger.domain.AuditEvent;
import ledger.repository.ScopedAuditQuery;
import ledger.security.ScopeResolver.VerifiedCaller;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// T080 [US3]: ledger page query performance (SC: p95 under 1 second at
// page size 50). It seeds a 3-church subtree and measures the list plus
// count pair the read endpoint serves. The measured p95 is printed.
@Testcontainers
class LedgerQueryPerformanceTest {

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("audit_ledger_perf")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  static final int TOTAL = 3000;
  static final int PAGE_SIZE = 50;
  static final int WARMUP = 5;
  static final int SAMPLES = 40;
  static final long P95_BUDGET_MS = 1000L;
  static final List<Long> SUBTREE = List.of(101L, 102L, 103L);

  static EntityManagerFactory entities;
  static ScopedAuditQuery query;
  static VerifiedCaller auditor;

  @BeforeAll
  static void migrateSeedAndWire() throws Exception {
    Flyway.configure()
        .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
        .locations("classpath:db/migration")
        .load()
        .migrate();
    entities = buildEntityManagerFactory();
    seedEvents();
    query = new ScopedAuditQuery(entities.createEntityManager());
    auditor = new VerifiedCaller("auditor", Set.of("103", "101", "102"), true);
  }

  @AfterAll
  static void close() {
    if (entities != null && entities.isOpen()) {
      entities.close();
    }
  }

  @Test
  void pageQueryP95StaysUnderOneSecondAtPageSize50() {
    for (int run = 0; run < WARMUP; run++) {
      query.list(auditor, null, 0, PAGE_SIZE);
      query.count(auditor, null);
    }
    List<Long> samples = new ArrayList<>();
    for (int run = 0; run < SAMPLES; run++) {
      long start = System.nanoTime();
      List<AuditEvent> page = query.list(auditor, null, 0, PAGE_SIZE);
      long total = query.count(auditor, null);
      samples.add((System.nanoTime() - start) / 1_000_000);
      assertEquals(PAGE_SIZE, page.size());
      assertEquals(TOTAL, total);
    }
    long p95 = percentile(samples, 95);
    System.out.println("LEDGER_QUERY_P95_MS=" + p95
        + " page_size=" + PAGE_SIZE + " samples=" + samples.size());
    assertTrue(p95 < P95_BUDGET_MS,
        "p95 " + p95 + " ms exceeds the " + P95_BUDGET_MS + " ms budget");
  }

  @Test
  void subtreePredicateReturnsEveryAuthorizedChurch() {
    List<AuditEvent> page = query.list(auditor, null, 0, 100);
    Set<Long> churches = page.stream().map(AuditEvent::getChurchId)
        .collect(Collectors.toSet());

    assertEquals(Set.of(101L, 102L, 103L), churches);
    assertEquals(100, page.size());
  }

  @Test
  void offsetPagesStayDisjoint() {
    List<UUID> first = ids(query.list(auditor, null, 0, PAGE_SIZE));
    List<UUID> second = ids(query.list(auditor, null, PAGE_SIZE, PAGE_SIZE));

    assertEquals(PAGE_SIZE, first.size());
    assertEquals(PAGE_SIZE, second.size());
    assertTrue(Collections.disjoint(first, second));
  }

  static List<UUID> ids(List<AuditEvent> events) {
    return events.stream().map(AuditEvent::getEventId).toList();
  }

  static long percentile(List<Long> samples, int percent) {
    List<Long> sorted = new ArrayList<>(samples);
    Collections.sort(sorted);
    int rank = (int) Math.ceil(percent / 100.0 * sorted.size());
    return sorted.get(Math.max(rank, 1) - 1);
  }

  static void seedEvents() throws Exception {
    Instant base = Instant.parse("2026-01-01T00:00:00Z");
    String sql = "INSERT INTO audit_event (event_id, server_ts, occurred_at, church_id,"
        + " producer_name, event_type, actor_id, actor_role, target_type, target_id,"
        + " category, action, source_service, correlation_id, outcome, schema_version,"
        + " idempotency_key, prior_hash, event_hash)"
        + " VALUES (?, ?, ?, ?, 'seed-service', 'seed.event', ?, 'SEED', 'MEMBER',"
        + " ?, 'DOMAIN', 'member.create', 'seed-service', ?, 'SUCCESS', 1, ?, ?, ?)";
    try (Connection conn = DriverManager.getConnection(
            MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        PreparedStatement insert = conn.prepareStatement(sql)) {
      for (int index = 0; index < TOTAL; index++) {
        Timestamp at = Timestamp.from(base.plusSeconds(index));
        insert.setString(1, UUID.randomUUID().toString());
        insert.setTimestamp(2, at);
        insert.setTimestamp(3, at);
        insert.setLong(4, SUBTREE.get(index % SUBTREE.size()));
        insert.setString(5, "actor-" + (index % 17));
        insert.setString(6, "target-" + (index % 23));
        insert.setString(7, UUID.randomUUID().toString());
        insert.setString(8, "idem-" + index);
        insert.setString(9, "prior-" + index);
        insert.setString(10, "hash-" + index);
        insert.addBatch();
        if ((index + 1) % 500 == 0) {
          insert.executeBatch();
        }
      }
      insert.executeBatch();
    }
  }

  static EntityManagerFactory buildEntityManagerFactory() {
    SimpleDriverDataSource dataSource = new SimpleDriverDataSource();
    dataSource.setDriverClass(com.mysql.cj.jdbc.Driver.class);
    dataSource.setUrl(MYSQL.getJdbcUrl());
    dataSource.setUsername(MYSQL.getUsername());
    dataSource.setPassword(MYSQL.getPassword());
    LocalContainerEntityManagerFactoryBean factory =
        new LocalContainerEntityManagerFactoryBean();
    factory.setDataSource(dataSource);
    factory.setPackagesToScan("ledger.domain");
    factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
    Properties properties = new Properties();
    properties.put("hibernate.hbm2ddl.auto", "validate");
    factory.setJpaProperties(properties);
    factory.afterPropertiesSet();
    return factory.getObject();
  }
}
