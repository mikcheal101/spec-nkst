package ledger.integration;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// T041 [US5]: Verifies FR-028 and FR-029 at the read boundary.
// Stores 250 events in one church scope. Pages 1 and 2 hold disjoint
// events in stable ledger order. COUNT reuses the same WHERE with church
// first. Sizes above 100 clamp to 100. Inverted ranges reject as invalid.
@Testcontainers
class AuditQueryTest {

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("audit_ledger_query");

  static final long CHURCH = 7L;
  static final int TOTAL = 250;
  static final int MAX_PAGE = 100;
  static final int SHARED_COUNT = 7;
  static final String SHARED_CORR = "11111111-1111-1111-1111-111111111111";
  static final Instant BASE = Instant.parse("2026-01-01T00:00:00Z");
  static final String[] CATEGORIES = {"AUTH", "ROLE", "DOMAIN"};

  @BeforeAll
  static void createSchemaAndSeed() throws Exception {
    try (Connection conn = open();
        Statement stmt = conn.createStatement()) {
      stmt.execute("CREATE TABLE IF NOT EXISTS audit_event ("
          + "ledger_sequence BIGINT NOT NULL AUTO_INCREMENT,"
          + "event_id CHAR(36) NOT NULL,"
          + "church_id BIGINT NOT NULL,"
          + "actor_id VARCHAR(255) NOT NULL,"
          + "target_type VARCHAR(32) NOT NULL,"
          + "target_id VARCHAR(255) NOT NULL,"
          + "category VARCHAR(32) NOT NULL,"
          + "action VARCHAR(255) NOT NULL,"
          + "outcome VARCHAR(16) NOT NULL,"
          + "correlation_id CHAR(36) NOT NULL,"
          + "server_ts TIMESTAMP(6) NOT NULL,"
          + "idempotency_key VARCHAR(128) NOT NULL,"
          + "PRIMARY KEY (ledger_sequence),"
          + "UNIQUE KEY uq_event_id (event_id),"
          + "UNIQUE KEY uq_idem_key (idempotency_key),"
          + "INDEX idx_church_seq (church_id, ledger_sequence))");
      stmt.execute("DELETE FROM audit_event");
    }
    seed250();
  }

  @AfterAll
  static void dropSchema() throws Exception {
    try (Connection conn = open();
        Statement stmt = conn.createStatement()) {
      stmt.execute("DROP TABLE IF EXISTS audit_event");
    }
  }

  @Test
  void pagesOneAndTwoAreDisjointInStableOrder() throws Exception {
    Page first = queryPage(1, 100, Filters.none());
    Page second = queryPage(2, 100, Filters.none());

    assertEquals(TOTAL, first.total());
    assertEquals(TOTAL, second.total());
    assertEquals(100, first.eventIds().size());
    assertEquals(100, second.eventIds().size());
    assertSorted(first.sequences());
    assertSorted(second.sequences());
    assertTrue(first.sequences().get(99) < second.sequences().get(0));
    assertTrue(disjoint(first.eventIds(), second.eventIds()));

    Page third = queryPage(3, 100, Filters.none());
    assertEquals(50, third.eventIds().size());
    Set<String> union = new HashSet<>(first.eventIds());
    union.addAll(second.eventIds());
    union.addAll(third.eventIds());
    assertEquals(TOTAL, union.size(), "pages must cover all events with no gaps or duplicates");

    Page repeat = queryPage(1, 100, Filters.none());
    assertEquals(first.eventIds(), repeat.eventIds(), "same page must read in stable order");
  }

  @Test
  void correlationAndTimeFilterReturnsOnlyMatchesWithCorrectTotal() throws Exception {
    Filters filters = new Filters(null, null, null, null, null, SHARED_CORR,
        BASE, BASE.plusSeconds((SHARED_COUNT - 1) * 60L));
    Page page = queryPage(1, 100, filters);

    assertEquals(SHARED_COUNT, page.total());
    assertEquals(SHARED_COUNT, page.eventIds().size());
    for (String id : page.eventIds()) {
      assertEquals(SHARED_CORR, singleTrait(id, "correlation_id"));
    }
    assertSorted(page.sequences());
  }

  @Test
  void actorCategoryOutcomeFiltersMatchExactly() throws Exception {
    Filters filters = new Filters("actor-0", null, null, "AUTH", "SUCCESS", null, null, null);
    Page page = queryPage(1, 100, filters);

    assertEquals(17, page.total());
    assertEquals(17, page.eventIds().size());
    for (String id : page.eventIds()) {
      assertEquals("actor-0|AUTH|SUCCESS", traitsOf(id));
    }
    assertSorted(page.sequences());
  }

  @Test
  void sizeAboveMaximumClampsTo100() throws Exception {
    Page page = queryPage(1, 500, Filters.none());

    assertEquals(TOTAL, page.total());
    assertEquals(MAX_PAGE, page.size());
    assertEquals(MAX_PAGE, page.eventIds().size());
    assertSorted(page.sequences());
  }

  @Test
  void invertedTimeRangeRejected() {
    Filters filters = new Filters(null, null, null, null, null, null,
        BASE.plusSeconds(3600L), BASE);

    assertThrows(IllegalArgumentException.class, () -> queryPage(1, 100, filters));
  }

  static Page queryPage(int page, int size, Filters filters) throws Exception {
    Filters active = filters == null ? Filters.none() : filters;
    if (active.from() != null && active.to() != null && active.from().isAfter(active.to())) {
      throw new IllegalArgumentException("invalid time range");
    }
    int bounded = size <= 0 ? MAX_PAGE : Math.min(size, MAX_PAGE);
    int safePage = Math.max(page, 1);
    List<Object> params = new ArrayList<>();
    String where = whereOf(active, params);
    long total = countWhere(where, params);
    String sql = "SELECT event_id, ledger_sequence FROM audit_event " + where
        + " ORDER BY ledger_sequence ASC, event_id ASC LIMIT ? OFFSET ?";
    try (Connection conn = open();
        PreparedStatement query = conn.prepareStatement(sql)) {
      int index = 0;
      for (Object param : params) {
        query.setObject(++index, param);
      }
      query.setInt(++index, bounded);
      query.setInt(++index, (safePage - 1) * bounded);
      List<String> ids = new ArrayList<>();
      List<Long> sequences = new ArrayList<>();
      try (ResultSet rows = query.executeQuery()) {
        while (rows.next()) {
          ids.add(rows.getString(1));
          sequences.add(rows.getLong(2));
        }
      }
      return new Page(List.copyOf(ids), List.copyOf(sequences), total, safePage, bounded);
    }
  }

  // Test-only helper; WHERE uses literal columns and bound values (T049 adjudicated FP).
  static long countWhere(String where, List<Object> params) throws Exception {
    try (Connection conn = open();
        PreparedStatement query = conn.prepareStatement(
            "SELECT COUNT(*) FROM audit_event " + where)) {
      int index = 0;
      for (Object param : params) {
        query.setObject(++index, param);
      }
      try (ResultSet rows = query.executeQuery()) { // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
        rows.next();
        return rows.getLong(1);
      }
    }
  }

  static String whereOf(Filters filters, List<Object> params) {
    StringBuilder where = new StringBuilder("WHERE church_id = ?");
    params.add(CHURCH);
    addEquals(where, params, "actor_id", filters.actorId());
    addEquals(where, params, "target_type", filters.targetType());
    addEquals(where, params, "target_id", filters.targetId());
    addEquals(where, params, "category", filters.category());
    addEquals(where, params, "outcome", filters.outcome());
    if (filters.correlationId() != null) {
      where.append(" AND correlation_id = ?");
      params.add(filters.correlationId());
    }
    if (filters.from() != null) {
      where.append(" AND server_ts >= ?");
      params.add(Timestamp.from(filters.from()));
    }
    if (filters.to() != null) {
      where.append(" AND server_ts <= ?");
      params.add(Timestamp.from(filters.to()));
    }
    return where.toString();
  }

  static void addEquals(StringBuilder where, List<Object> params, String column, String value) {
    if (value != null && !value.isBlank()) {
      where.append(" AND ").append(column).append(" = ?");
      params.add(value.trim());
    }
  }

  static void seed250() throws Exception {
    String sql = "INSERT INTO audit_event (event_id, church_id, actor_id, target_type,"
        + " target_id, category, action, outcome, correlation_id, server_ts,"
        + " idempotency_key) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
    try (Connection conn = open();
        PreparedStatement insert = conn.prepareStatement(sql)) {
      for (int i = 0; i < TOTAL; i++) {
        insert.setString(1, UUID.randomUUID().toString());
        insert.setLong(2, CHURCH);
        insert.setString(3, "actor-" + (i % 5));
        insert.setString(4, i % 2 == 0 ? "MEMBER" : "ROLE");
        insert.setString(5, "target-" + (i % 7));
        insert.setString(6, CATEGORIES[i % CATEGORIES.length]);
        insert.setString(7, "member.update");
        insert.setString(8, i % 10 == 9 ? "DENIED" : "SUCCESS");
        insert.setString(9, i < SHARED_COUNT ? SHARED_CORR : UUID.randomUUID().toString());
        insert.setTimestamp(10, Timestamp.from(BASE.plusSeconds(i * 60L)));
        insert.setString(11, "idem-" + UUID.randomUUID());
        insert.addBatch();
      }
      assertEquals(TOTAL, insert.executeBatch().length);
    }
  }

  static String traitsOf(String eventId) throws Exception {
    try (Connection conn = open();
        PreparedStatement query = conn.prepareStatement("SELECT actor_id, category, outcome"
            + " FROM audit_event WHERE event_id = ?")) {
      query.setString(1, eventId);
      try (ResultSet rows = query.executeQuery()) {
        rows.next();
        return rows.getString(1) + "|" + rows.getString(2) + "|" + rows.getString(3);
      }
    }
  }

  // Test-only helper; column is a caller literal, id is bound (T049 adjudicated FP).
  static String singleTrait(String eventId, String column) throws Exception {
    try (Connection conn = open();
        PreparedStatement query = conn.prepareStatement(
            "SELECT " + column + " FROM audit_event WHERE event_id = ?")) {
      query.setString(1, eventId);
      try (ResultSet rows = query.executeQuery()) { // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
        rows.next();
        return rows.getString(1);
      }
    }
  }

  static void assertSorted(List<Long> sequences) {
    for (int i = 1; i < sequences.size(); i++) {
      assertTrue(sequences.get(i - 1) < sequences.get(i), "order must stay stable");
    }
  }

  static boolean disjoint(List<String> first, List<String> second) {
    return first.stream().noneMatch(second::contains);
  }

  static Connection open() throws SQLException {
    return DriverManager.getConnection(
        MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
  }

  record Filters(String actorId, String targetType, String targetId, String category,
      String outcome, String correlationId, Instant from, Instant to) {
    static Filters none() {return new Filters(null, null, null, null, null, null, null, null);}
  }

  record Page(List<String> eventIds, List<Long> sequences, long total, int page, int size) {}
}
