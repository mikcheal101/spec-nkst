package ledger.integration;

import jakarta.persistence.EntityManagerFactory;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import ledger.domain.AuditEvent;
import ledger.config.ErrorHandler;
import ledger.repository.ScopedAuditQuery;
import ledger.security.ScopeResolver;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Covers per-filter predicates, inverted range, clamp/offset sanitize,
// count-WHERE parity, and out-of-scope findByEventId for ScopedAuditQuery.
@Testcontainers
class ScopedAuditQueryFiltersTest {

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("audit_ledger_filters")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  static final ScopeResolver.VerifiedCaller CALLER =
      new ScopeResolver.VerifiedCaller("admin-a", Set.of("101"), true);
  static final ScopeResolver.VerifiedCaller OTHER =
      new ScopeResolver.VerifiedCaller("admin-b", Set.of("202"), true);

  static EntityManagerFactory entities;
  static Instant t1;
  static Instant t2;
  static UUID eventA;
  static UUID corrA;
  static UUID corrB;

  @BeforeAll
  static void migrate() throws Exception {
    Flyway.configure()
        .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
        .locations("classpath:db/migration")
        .load()
        .migrate();
    SimpleDriverDataSource dataSource = new SimpleDriverDataSource();
    dataSource.setDriverClass(com.mysql.cj.jdbc.Driver.class);
    dataSource.setUrl(MYSQL.getJdbcUrl());
    dataSource.setUsername(MYSQL.getUsername());
    dataSource.setPassword(MYSQL.getPassword());
    LocalContainerEntityManagerFactoryBean factory = new LocalContainerEntityManagerFactoryBean();
    factory.setDataSource(dataSource);
    factory.setPackagesToScan("ledger.domain");
    factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
    Properties properties = new Properties();
    properties.put("hibernate.hbm2ddl.auto", "validate");
    factory.setJpaProperties(properties);
    factory.afterPropertiesSet();
    entities = factory.getObject();
  }

  @AfterAll
  static void close() {
    if (entities != null && entities.isOpen()) {
      entities.close();
    }
  }

  @BeforeEach
  void seed() throws Exception {
    try (Connection conn = open();
        Statement clear = conn.createStatement()) {
      // TRUNCATE, not DELETE: the V2 append-only trigger blocks every
      // row delete by design, and TRUNCATE fires no DELETE triggers.
      clear.execute("TRUNCATE TABLE audit_event");
    }
    // Truncate to millis: MySQL DATETIME(6) keeps micros, so full-nano
    // instants would never equal their stored form in range filters.
    t1 = Instant.now().minusSeconds(7200).truncatedTo(ChronoUnit.MILLIS);
    t2 = Instant.now().minusSeconds(3600).truncatedTo(ChronoUnit.MILLIS);
    corrA = UUID.randomUUID();
    corrB = UUID.randomUUID();
    // V4 makes prior_hash unique: each seed row chains a distinct prior hash
    // instead of repeating the single genesis value.
    eventA = insert(101L, "alice", AuditEvent.TargetType.MEMBER, "m-1",
        AuditEvent.Category.DOMAIN, "member.create", AuditEvent.Outcome.SUCCESS, corrA, t1,
        "GENESIS");
    insert(101L, "bob", AuditEvent.TargetType.ROLE, "r-9",
        AuditEvent.Category.ROLE, "role.update", AuditEvent.Outcome.DENIED, corrB, t2,
        "seed-prior-b");
    insert(202L, "alice", AuditEvent.TargetType.MEMBER, "m-1",
        AuditEvent.Category.DOMAIN, "member.create", AuditEvent.Outcome.SUCCESS, corrA, t1,
        "seed-prior-c");
  }

  @Test
  void actorIdFilter() {
    assertEquals(1, query().list(CALLER, f("alice", null, null, null, null, null, null, null, null, null), 0, 10).size());
  }

  @Test
  void targetTypeFilter() {
    assertEquals(1, query().list(CALLER, f(null, AuditEvent.TargetType.ROLE, null, null, null, null, null, null, null, null), 0, 10).size());
  }

  @Test
  void targetIdFilter() {
    assertEquals(1, query().list(CALLER, f(null, null, "r-9", null, null, null, null, null, null, null), 0, 10).size());
  }

  @Test
  void categoryFilter() {
    assertEquals(1, query().list(CALLER, f(null, null, null, AuditEvent.Category.ROLE, null, null, null, null, null, null), 0, 10).size());
  }

  @Test
  void actionFilter() {
    assertEquals(1, query().list(CALLER, f(null, null, null, null, "role.update", null, null, null, null, null), 0, 10).size());
  }

  @Test
  void outcomeFilter() {
    var rows = query().list(CALLER, f(null, null, null, null, null, AuditEvent.Outcome.DENIED, null, null, null, null), 0, 10);
    assertEquals(1, rows.size());
    assertEquals("bob", rows.get(0).getActorId());
  }

  @Test
  void correlationIdFilter() {
    assertEquals(1, query().list(CALLER, f(null, null, null, null, null, null, corrB, null, null, null), 0, 10).size());
  }

  @Test
  void timeRangeFilter() {
    var rows = query().list(CALLER, f(null, null, null, null, null, null, null, t2, t2, null), 0, 10);
    assertEquals(1, rows.size());
    assertEquals("bob", rows.get(0).getActorId());
  }

  @Test
  void afterSequenceFilter() {
    ScopedAuditQuery q = query();
    long first = q.list(CALLER, null, 0, 10).get(0).getLedgerSequence();
    var rows = q.list(CALLER, f(null, null, null, null, null, null, null, null, null, first), 0, 10);
    assertEquals(1, rows.size());
    assertEquals("bob", rows.get(0).getActorId());
  }

  @Test
  void nullAndBlankFiltersReturnWholeScope() {
    assertEquals(2, query().list(CALLER, null, 0, 10).size());
    assertEquals(2, query().list(CALLER, f("  ", null, " ", null, "", null, null, null, null, null), 0, 10).size());
  }

  @Test
  void invertedRangeThrows() {
    ScopedAuditQuery q = query();
    var bad = f(null, null, null, null, null, null, null, t2, t1, null);
    ErrorHandler.ValidationFailedException listFailed = assertThrows(
        ErrorHandler.ValidationFailedException.class, () -> q.list(CALLER, bad, 0, 10));
    ErrorHandler.ValidationFailedException countFailed = assertThrows(
        ErrorHandler.ValidationFailedException.class, () -> q.count(CALLER, bad));
    assertEquals("to", listFailed.fieldName());
    assertEquals("to", countFailed.fieldName());
  }

  @Test
  void countMatchesWhere() {
    ScopedAuditQuery q = query();
    var filters = f("bob", null, null, null, null, null, null, null, null, null);
    assertEquals(q.list(CALLER, filters, 0, 10).size(), q.count(CALLER, filters));
    assertEquals(2, q.count(CALLER, null));
  }

  @Test
  void limitClampAndNegativeOffsetSanitized() {
    ScopedAuditQuery q = query();
    assertEquals(2, q.list(CALLER, null, -5, 10).size());
    assertEquals(2, q.list(CALLER, null, 0, 0).size());
    assertEquals(2, q.list(CALLER, null, 0, 1000).size());
    assertEquals(1, q.list(CALLER, null, 1, 1).size());
  }

  @Test
  void findByEventIdInScope() {
    assertTrue(query().findByEventIdInScope(CALLER, eventA).isPresent());
    assertTrue(query().findByEventIdInScope(OTHER, eventA).isEmpty());
    assertTrue(query().findByEventIdInScope(CALLER, UUID.randomUUID()).isEmpty());
  }

  static ScopedAuditQuery query() {
    return new ScopedAuditQuery(entities.createEntityManager());
  }

  static ScopedAuditQuery.Filters f(String actorId, AuditEvent.TargetType targetType, String targetId,
      AuditEvent.Category category, String action, AuditEvent.Outcome outcome,
      UUID correlationId, Instant from, Instant to, Long afterSequence) {
    return new ScopedAuditQuery.Filters(actorId, targetType, targetId, category,
        action, outcome, correlationId, from, to, afterSequence);
  }

  static Connection open() throws Exception {
    return DriverManager.getConnection(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
  }

  static UUID insert(long churchId, String actorId, AuditEvent.TargetType targetType, String targetId,
      AuditEvent.Category category, String action, AuditEvent.Outcome outcome,
      UUID correlationId, Instant serverTs, String priorHash) throws Exception {
    UUID eventId = UUID.randomUUID();
    try (Connection conn = open();
        PreparedStatement insert = conn.prepareStatement("INSERT INTO audit_event"
            + " (event_id, server_ts, occurred_at, church_id, producer_name, event_type,"
            + " actor_id, actor_role, target_type, target_id, category, action,"
            + " source_service, correlation_id, outcome, schema_version, idempotency_key,"
            + " prior_hash, event_hash)"
            + " VALUES (?, ?, ?, ?, 'seed-service', 'seed.event',"
            + " ?, 'SEED', ?, ?, ?, ?,"
            + " 'seed-service', ?, ?, 1, ?, ?, 'seed')")) {
      insert.setString(1, eventId.toString());
      insert.setTimestamp(2, Timestamp.from(serverTs));
      insert.setTimestamp(3, Timestamp.from(serverTs));
      insert.setLong(4, churchId);
      insert.setString(5, actorId);
      insert.setString(6, targetType.name());
      insert.setString(7, targetId);
      insert.setString(8, category.name());
      insert.setString(9, action);
      insert.setString(10, correlationId.toString());
      insert.setString(11, outcome.name());
      insert.setString(12, "idem-" + UUID.randomUUID());
      insert.setString(13, priorHash);
      assertEquals(1, insert.executeUpdate());
    }
    return eventId;
  }
}
