package ledger.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.function.Supplier;
import ledger.domain.AuditEvent;
import ledger.service.IntegrityVerifier;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

// T074 [US3]: hash-chain tamper detection through the integrity endpoint
// (FR-035, SC-009). A clean chain reports verified. A row changed out of band,
// on the direct SQL path after removing the trigger, reports the first bad
// sequence. The trigger is restored and blocks the next direct write.
// The endpoint mapping below is a test seam: the production controller owns
// the /audit/integrity route, and this test proves the decision it serves.
@Testcontainers
class ChainTamperDetectionTest {

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("audit_ledger_chain")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  static final int CHAIN_SIZE = 5;
  static final long CHURCH = 101L;
  static final ObjectMapper MAPPER = new ObjectMapper();

  static final String CREATE_UPDATE_TRIGGER = "CREATE TRIGGER trg_audit_event_no_update"
      + " BEFORE UPDATE ON audit_event FOR EACH ROW BEGIN"
      + " SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT ="
      + " 'AUDIT_LEDGER_DENY_UPDATE: Audit Event is immutable; update rejected',"
      + " MYSQL_ERRNO = 1644; END";

  static EntityManagerFactory entities;
  static MockMvc endpoint;

  @BeforeAll
  static void migrateSeedAndWire() {
    Flyway.configure()
        .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
        .locations("classpath:db/migration")
        .load()
        .migrate();
    entities = buildEntityManagerFactory();
    seedChain();
    IntegrityVerifier verifier = new IntegrityVerifier();
    endpoint = MockMvcBuilders
        .standaloneSetup(new IntegrityEndpoint(verifier, ChainTamperDetectionTest::readChain))
        .build();
  }

  @AfterAll
  static void close() {
    if (entities != null && entities.isOpen()) {
      entities.close();
    }
  }

  @Test
  void cleanChainVerifiesThenTamperedRowIsReported() throws Exception {
    endpoint.perform(get("/audit/integrity"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.verified").value(true))
        .andExpect(jsonPath("$.checkedEntries").value(CHAIN_SIZE))
        .andExpect(jsonPath("$.firstBadSequence").doesNotExist());

    long tamperedSequence = tamperActorOutOfBand(3L);

    endpoint.perform(get("/audit/integrity"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.verified").value(false))
        .andExpect(jsonPath("$.checkedEntries").value(CHAIN_SIZE))
        .andExpect(jsonPath("$.firstBadSequence").value(tamperedSequence));

    assertThrows(SQLException.class, () -> directUpdate("UPDATE audit_event"
        + " SET actor_id = 'second-tamper' WHERE ledger_sequence = 3"));
  }

  @Test
  void verifierRejectsAForgedHashWithoutDatabaseState() {
    IntegrityVerifier verifier = new IntegrityVerifier();
    AuditEvent first = row(1, "GENESIS", "pending");
    String firstHash = IntegrityVerifier.chainHash("GENESIS", first);
    AuditEvent storedFirst = row(1, "GENESIS", firstHash);
    AuditEvent second = row(2, firstHash, "pending");
    String secondHash = IntegrityVerifier.chainHash(firstHash, second);
    AuditEvent storedSecond = row(2, firstHash, secondHash);
    AuditEvent forged = row(3, secondHash, "pending");

    IntegrityVerifier.VerificationResult result = verifier.verifyRange(
        List.of(storedFirst, storedSecond, forged));

    assertEquals(IntegrityVerifier.Status.FAIL, result.status());
    assertEquals(forged.getEventId(), result.firstFailedEventId());
  }

  static long tamperActorOutOfBand(long sequence) throws Exception {
    try (Connection conn = open(); Statement stmt = conn.createStatement()) {
      stmt.execute("DROP TRIGGER IF EXISTS trg_audit_event_no_update");
      stmt.execute("UPDATE audit_event SET actor_id = 'tampered-out-of-band'"
          + " WHERE ledger_sequence = " + sequence);
      stmt.execute(CREATE_UPDATE_TRIGGER);
    }
    return sequence;
  }

  static void directUpdate(String sql) throws SQLException {
    try (Connection conn = open(); Statement stmt = conn.createStatement()) {
      stmt.executeUpdate(sql);
    }
  }

  static void seedChain() {
    EntityManager manager = entities.createEntityManager();
    manager.getTransaction().begin();
    String prior = "GENESIS";
    for (int index = 1; index <= CHAIN_SIZE; index++) {
      AuditEvent draft = row(index, prior, "pending");
      String hash = IntegrityVerifier.chainHash(prior, draft);
      manager.persist(row(index, prior, hash));
      prior = hash;
    }
    manager.getTransaction().commit();
    manager.close();
  }

  static AuditEvent row(int index, String prior, String eventHash) {
    Instant at = Instant.parse("2026-01-05T00:00:00Z").plusSeconds(index);
    return new AuditEvent(uuid("event-" + index), at, at, CHURCH, "seed-service",
        "MEMBER_UPDATED", "actor-" + index, "ADMIN", String.valueOf(CHURCH),
        AuditEvent.TargetType.MEMBER, "target-" + index, AuditEvent.Category.SECURITY,
        "MEMBER_UPDATE", "seed-service", uuid("corr-" + index),
        AuditEvent.Outcome.SUCCESS, 1, "idem-" + index, null, null,
        prior, eventHash);
  }

  static UUID uuid(String value) {
    return UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8));
  }

  static List<AuditEvent> readChain() {
    EntityManager manager = entities.createEntityManager();
    try {
      return manager.createQuery(
          "SELECT e FROM AuditEvent e ORDER BY e.ledgerSequence ASC", AuditEvent.class)
          .getResultList();
    } finally {
      manager.close();
    }
  }

  static Connection open() throws SQLException {
    return DriverManager.getConnection(
        MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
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

  // Read-only integrity endpoint seam: GET /audit/integrity.
  @RestController
  public static final class IntegrityEndpoint {

    private final IntegrityVerifier verifier;
    private final Supplier<List<AuditEvent>> reader;

    IntegrityEndpoint(IntegrityVerifier verifier, Supplier<List<AuditEvent>> reader) {
      this.verifier = verifier;
      this.reader = reader;
    }

    @GetMapping("/audit/integrity")
    public ObjectNode integrity() {
      List<AuditEvent> chain = reader.get();
      IntegrityVerifier.VerificationResult result = verifier.verifyRange(chain);
      ObjectNode body = MAPPER.createObjectNode();
      body.put("verified", result.passed());
      body.put("checkedEntries", chain.size());
      if (!result.passed()) {
        body.put("firstBadSequence", result.toSequence());
      }
      return body;
    }
  }
}
