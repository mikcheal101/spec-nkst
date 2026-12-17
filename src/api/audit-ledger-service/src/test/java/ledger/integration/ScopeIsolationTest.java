package ledger.integration;

import tools.jackson.databind.JsonNode;
import jakarta.persistence.EntityManagerFactory;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import ledger.controller.AuditReadController;
import ledger.repository.ScopedAuditQuery;
import ledger.security.ScopeResolver;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// T037 [US4]: Verifies FR-023, FR-024, and FR-026 at the read boundary.
// Church A reads its own scope and sees only church A events. Church A
// reading church B scope gets 403 with zero events and zero side effects.
// Scope derives server-side from the verified caller on every read.
// Per FR-043a a verified multi-church principal reads its whole subtree,
// while missing, unverified, empty, or non-numeric scope still denies.
// Setup runs the real Flyway migrations (V1 schema plus V2 guards) and
// boots real JPA, so the scoped WHERE runs against production SQL.
@Testcontainers
class ScopeIsolationTest {

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("audit_ledger_scope")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  static final String CHURCH_A = "101";
  static final String CHURCH_B = "202";
  static final String CHURCH_C = "303";

  static final ScopeResolver.VerifiedCaller CALLER_A =
      new ScopeResolver.VerifiedCaller("admin-a", Set.of(CHURCH_A), true);

  static EntityManagerFactory entities;
  static ScopedAuditQuery scoped;

  // Seed chain state: first row takes GENESIS, later rows chain forward.
  static String lastPrior = "GENESIS";
  static final AtomicInteger insertCount = new AtomicInteger(0);

  @BeforeAll
  static void createSchemaAndSeed() throws Exception {
    Flyway.configure()
        .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
        .locations("classpath:db/migration")
        .load()
        .migrate();
    entities = buildEntityManagerFactory();
    scoped = new ScopedAuditQuery(entities.createEntityManager());
    clearRows();
    insertEvent(CHURCH_A, "admin-a", "member.create");
    insertEvent(CHURCH_A, "admin-a", "role.update");
    insertEvent(CHURCH_B, "admin-b", "member.create");
    insertEvent(CHURCH_C, "admin-c", "member.create");
  }

  @AfterAll
  static void dropSchema() throws Exception {
    if (entities != null && entities.isOpen()) {
      entities.close();
    }
  }

  static EntityManagerFactory buildEntityManagerFactory() {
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
    return factory.getObject();
  }

  @Test
  void ownScopePassReturnsOnlyOwnChurchEvents() {
    ResponseEntity<JsonNode> response = controller().list(CHURCH_A, CALLER_A);

    assertEquals(200, response.getStatusCode().value());
    JsonNode body = response.getBody();
    assertTrue(body != null && body.path("total").asInt() == 2);
    assertEquals(2, body.path("events").size());
    for (JsonNode item : body.path("events")) {
      assertEquals(CHURCH_A, item.path("church_id").asText());
    }
    assertTrue(body.toString().contains(CHURCH_A));
  }

  @Test
  void crossTenantReadDeniedWith403AndZeroEvents() throws Exception {
    int before = totalRowCount();

    ResponseEntity<JsonNode> response = controller().list(CHURCH_B, CALLER_A);

    assertEquals(403, response.getStatusCode().value());
    assertZeroEvents(response.getBody());
    assertEquals(before, totalRowCount(), "denial must cause zero side effects");
  }

  @Test
  void missingScopeDeniedWith403AndZeroEvents() throws Exception {
    ScopeResolver.VerifiedCaller noScope =
        new ScopeResolver.VerifiedCaller("admin-a", Set.of(), true);
    int before = totalRowCount();

    ResponseEntity<JsonNode> response = controller().list(CHURCH_A, noScope);

    assertEquals(403, response.getStatusCode().value());
    assertZeroEvents(response.getBody());
    assertEquals(before, totalRowCount(), "denial must cause zero side effects");
  }

  @Test
  void multiChurchSubtreePrincipalIsScopedToSubtree() {
    ScopeResolver.VerifiedCaller subtree = new ScopeResolver.VerifiedCaller(
        "admin-a", Set.of(CHURCH_A, CHURCH_B), true);

    ResponseEntity<JsonNode> response = controller().list(CHURCH_A, subtree);

    assertEquals(200, response.getStatusCode().value());
    JsonNode body = response.getBody();
    assertEquals(3, body.path("total").asInt());
    assertEquals(3, body.path("events").size());
    for (JsonNode item : body.path("events")) {
      assertTrue(Set.of(CHURCH_A, CHURCH_B).contains(item.path("church_id").asText()),
          "subtree read must not leak church C");
    }
  }

  @Test
  void requestedChurchOutsideSubtreeDeniedWith403AndZeroEvents() throws Exception {
    ScopeResolver.VerifiedCaller subtree = new ScopeResolver.VerifiedCaller(
        "admin-a", Set.of(CHURCH_A, CHURCH_B), true);
    int before = totalRowCount();

    ResponseEntity<JsonNode> response = controller().list(CHURCH_C, subtree);

    assertEquals(403, response.getStatusCode().value());
    assertZeroEvents(response.getBody());
    assertEquals(before, totalRowCount(), "denial must cause zero side effects");
  }

  @Test
  void unverifiedScopeDeniedWith403AndZeroEvents() throws Exception {
    ScopeResolver.VerifiedCaller unverified = new ScopeResolver.VerifiedCaller(
        "admin-a", Set.of(CHURCH_A), false);
    int before = totalRowCount();

    ResponseEntity<JsonNode> response = controller().list(CHURCH_A, unverified);

    assertEquals(403, response.getStatusCode().value());
    assertZeroEvents(response.getBody());
    assertEquals(before, totalRowCount(), "denial must cause zero side effects");
  }

  @Test
  void nonNumericScopeDeniedWith403AndZeroEvents() throws Exception {
    ScopeResolver.VerifiedCaller bad = new ScopeResolver.VerifiedCaller(
        "admin-a", Set.of(CHURCH_A, "not-a-church"), true);
    int before = totalRowCount();

    ResponseEntity<JsonNode> response = controller().list(CHURCH_A, bad);

    assertEquals(403, response.getStatusCode().value());
    assertZeroEvents(response.getBody());
    assertEquals(before, totalRowCount(), "denial must cause zero side effects");
  }

  @Test
  void noIdentityDeniedWith401AndZeroEvents() throws Exception {
    int before = totalRowCount();

    ResponseEntity<JsonNode> response = controller().list(CHURCH_A, null);

    assertEquals(401, response.getStatusCode().value());
    assertZeroEvents(response.getBody());
    assertEquals(before, totalRowCount(), "denial must cause zero side effects");
  }

  static AuditReadController controller() {
    return new AuditReadController(scoped);
  }

  static void assertZeroEvents(JsonNode body) {
    if (body == null || body.isNull()) {
      return;
    }
    assertEquals(0, body.path("events").size(), "denial must return zero events");
    assertEquals(0, body.path("total").asInt(0), "denial must report zero total");
    String raw = body.toString();
    assertTrue(!raw.contains(CHURCH_A) || raw.contains("code"),
        "denial must carry a fixed code and no event rows");
  }

  static Connection open() throws Exception {
    return DriverManager.getConnection(
        MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
  }

  static void clearRows() throws Exception {
    try (Connection conn = open();
        Statement stmt = conn.createStatement()) {
      stmt.execute("DELETE FROM audit_event");
    }
  }

  static void insertEvent(String churchId, String actorId, String action) throws Exception {
    // Chain distinct priors: V4 enforces UNIQUE(prior_hash) on the ledger.
    String prior = "GENESIS".equals(lastPrior) ? "GENESIS" : lastPrior;
    try (Connection conn = open();
        PreparedStatement insert = conn.prepareStatement("INSERT INTO audit_event"
            + " (event_id, server_ts, occurred_at, church_id, producer_name, event_type,"
            + " actor_id, actor_role, target_type, target_id, category, action,"
            + " source_service, outcome, schema_version, idempotency_key,"
            + " prior_hash, event_hash)"
            + " VALUES (?, NOW(6), NOW(6), ?, 'seed-service', 'seed.event',"
            + " ?, 'SEED', 'MEMBER', 'member-1', 'DOMAIN', ?,"
            + " 'seed-service', 'SUCCESS', 1, ?, ?, 'seed')")) {
      insert.setString(1, UUID.randomUUID().toString());
      insert.setLong(2, Long.parseLong(churchId));
      insert.setString(3, actorId);
      insert.setString(4, action);
      insert.setString(5, "idem-" + UUID.randomUUID());
      insert.setString(6, prior);
      assertEquals(1, insert.executeUpdate());
      lastPrior = "seed-prior-" + insertCount.incrementAndGet();
    }
  }

  static int totalRowCount() throws Exception {
    try (Connection conn = open();
        Statement stmt = conn.createStatement();
        ResultSet rows = stmt.executeQuery("SELECT COUNT(*) FROM audit_event")) {
      rows.next();
      return rows.getInt(1);
    }
  }
}
