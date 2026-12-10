package ledger.integration;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import ledger.domain.LedgerClock;
import ledger.repository.AuditListQuery;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// T047 [Polish]: Proves FR-003 and spec edge cases for clock behaviour.
// A backward wall-clock step or leap-second repeat never moves server
// timestamps backward. Skewed out-of-order occurred-at values stay as
// data only. Reads always order by ledger sequence, then event identifier.
@Testcontainers
class ClockSkewTest {

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("audit_ledger_skew");

  static final long CHURCH = 11L;
  static final Instant BASE = Instant.parse("2026-03-01T00:00:00Z");

  // Inserted in descending identifier order so identifier order alone
  // would read the rows backward. Ledger order must still win.
  static final String[] IDS = {
      "f0000000-0000-4000-8000-000000000001",
      "e0000000-0000-4000-8000-000000000002",
      "d0000000-0000-4000-8000-000000000003",
      "c0000000-0000-4000-8000-000000000004",
      "b0000000-0000-4000-8000-000000000005",
      "a0000000-0000-4000-8000-000000000006",
      "90000000-0000-4000-8000-000000000007",
      "80000000-0000-4000-8000-000000000008"};

  // Skewed producer times, deliberately out of order: one hour ahead,
  // one hour behind, near ties, a day ahead, and a day behind.
  static final long[] OCCUR_OFFSETS = {3600L, -3600L, 5L, -5L, 0L, 86400L, -86400L, 1L};

  // Wall-clock observations: forward, then a backward NTP step, then a
  // repeated second for a leap second, then a second backward step.
  static final long[] WALL_OFFSETS = {0L, 10L, -30L, 10L, 11L, -60L, 60L, 61L};

  @BeforeAll
  static void createSchema() throws Exception {
    try (Connection conn = open();
        Statement stmt = conn.createStatement()) {
      stmt.execute("CREATE TABLE IF NOT EXISTS audit_event ("
          + "ledger_sequence BIGINT NOT NULL AUTO_INCREMENT,"
          + "event_id CHAR(36) NOT NULL,"
          + "church_id BIGINT NOT NULL,"
          + "actor_id VARCHAR(255) NOT NULL,"
          + "server_ts TIMESTAMP(6) NOT NULL,"
          + "occurred_at TIMESTAMP(6) NOT NULL,"
          + "idempotency_key VARCHAR(128) NOT NULL,"
          + "PRIMARY KEY (ledger_sequence),"
          + "UNIQUE KEY uq_event_id (event_id),"
          + "UNIQUE KEY uq_idem_key (idempotency_key),"
          + "INDEX idx_church_seq (church_id, ledger_sequence))");
    }
  }

  @AfterAll
  static void dropSchema() throws Exception {
    try (Connection conn = open();
        Statement stmt = conn.createStatement()) {
      stmt.execute("DROP TABLE IF EXISTS audit_event");
    }
  }

  @Test
  void clockStaysMonotonicAcrossBackwardStepAndLeapRepeat() {
    LedgerClock clock = new LedgerClock(Clock.systemUTC());
    Instant first = clock.tick(BASE);
    Instant afterBackwardStep = clock.tick(BASE.minusSeconds(30L));
    Instant afterLeapRepeat = clock.tick(first);
    assertEquals(first, afterBackwardStep, "backward step must repeat last value");
    assertEquals(first, afterLeapRepeat, "leap repeat must repeat last value");
    assertEquals(first, clock.tick(null), "null observation must keep last value");
    clock.restore(BASE.minusSeconds(3600L));
    assertEquals(first, clock.last(), "restore must never step backward");
    clock.restore(BASE.plusSeconds(3600L));
    assertEquals(BASE.plusSeconds(3600L), clock.last(), "restore must adopt later max");
    assertEquals(ZoneOffset.UTC, clock.zone(), "ledger clock must report UTC");
  }

  @Test
  void skewedOccurredAtKeepsLedgerSequenceOrder() throws Exception {
    clearRows();
    List<Instant> serverStamps = appendSkewedBatch("skew");
    List<Row> rows = readLedgerOrder();
    assertEquals(IDS.length, rows.size(), "every skewed event must append once");
    assertLedgerOrderMatchesInsert(rows);
    assertServerStampsMonotonic(rows, serverStamps);
    assertOccurredAtOutOfOrder(rows);
    assertServerStampsRepeatLastOnBackwardStep(serverStamps);
  }

  @Test
  void sequenceThenIdentifierOrderIsStable() throws Exception {
    assertEquals("ledger_sequence ASC, event_id ASC", AuditListQuery.STABLE_ORDER);
    clearRows();
    appendSkewedBatch("tiebreak");
    List<Row> rows = readLedgerOrder();
    List<Row> resorted = new ArrayList<>(rows);
    resorted.sort(Comparator.comparingLong(Row::sequence).thenComparing(Row::eventId));
    assertEquals(mappedIds(rows), mappedIds(resorted), "ledger order must equal sort");
    assertFalse(isIdentifierAscending(rows), "identifier order alone must differ");
    assertTiebreakOnEqualSequence();
  }

  static void assertTiebreakOnEqualSequence() {
    List<Row> tied = List.of(
        new Row(1L, "f0000000-0000-4000-8000-000000000001", BASE, BASE),
        new Row(1L, "80000000-0000-4000-8000-000000000008", BASE, BASE));
    List<Row> sorted = new ArrayList<>(tied);
    sorted.sort(Comparator.comparingLong(Row::sequence).thenComparing(Row::eventId));
    assertEquals("80000000-0000-4000-8000-000000000008", sorted.get(0).eventId());
  }

  static List<Instant> appendSkewedBatch(String prefix) throws Exception {
    LedgerClock clock = new LedgerClock(Clock.fixed(BASE, ZoneOffset.UTC));
    List<Instant> serverStamps = new ArrayList<>();
    for (int i = 0; i < IDS.length; i++) {
      Instant serverTs = clock.tick(BASE.plusSeconds(WALL_OFFSETS[i]));
      Instant occurredAt = BASE.plusSeconds(OCCUR_OFFSETS[i]);
      insertRow(IDS[i], occurredAt, serverTs, prefix + "-idem-" + i);
      serverStamps.add(serverTs);
    }
    return List.copyOf(serverStamps);
  }

  static void assertLedgerOrderMatchesInsert(List<Row> rows) {
    for (int i = 0; i < rows.size(); i++) {
      assertEquals(IDS[i], rows.get(i).eventId(), "ledger order must follow insert order");
    }
    for (int i = 1; i < rows.size(); i++) {
      assertTrue(rows.get(i - 1).sequence() < rows.get(i).sequence(), "sequence must rise");
    }
  }

  static void assertServerStampsMonotonic(List<Row> rows, List<Instant> expected) {
    for (int i = 0; i < rows.size(); i++) {
      assertEquals(expected.get(i), rows.get(i).serverTs(), "server time must persist as issued");
    }
    for (int i = 1; i < expected.size(); i++) {
      assertFalse(expected.get(i).isBefore(expected.get(i - 1)), "server time must not step back");
    }
  }

  static void assertOccurredAtOutOfOrder(List<Row> rows) throws Exception {
    boolean outOfOrder = false;
    for (int i = 1; i < rows.size(); i++) {
      if (rows.get(i - 1).occurredAt().isAfter(rows.get(i).occurredAt())) {
        outOfOrder = true;
      }
    }
    assertTrue(outOfOrder, "skewed occurred-at values must stay out of order as data");
    assertEquals(BASE.plusSeconds(3600L), rows.get(0).occurredAt(), "first skew must persist");
    assertEquals(BASE.minusSeconds(3600L), rows.get(1).occurredAt(), "second skew must persist");
  }

  static void assertServerStampsRepeatLastOnBackwardStep(List<Instant> serverStamps) {
    assertEquals(serverStamps.get(1), serverStamps.get(2), "first backward step must repeat last");
    assertEquals(serverStamps.get(1), serverStamps.get(3), "leap repeat must repeat last");
    assertEquals(serverStamps.get(4), serverStamps.get(5), "second backward step must repeat last");
  }

  static void insertRow(String eventId, Instant occurredAt, Instant serverTs, String key)
      throws Exception {
    String sql = "INSERT INTO audit_event (event_id, church_id, actor_id,"
        + " server_ts, occurred_at, idempotency_key) VALUES (?, ?, ?, ?, ?, ?)";
    try (Connection conn = open();
        PreparedStatement insert = conn.prepareStatement(sql)) {
      insert.setString(1, eventId);
      insert.setLong(2, CHURCH);
      insert.setString(3, "skew-producer");
      insert.setTimestamp(4, Timestamp.from(serverTs));
      insert.setTimestamp(5, Timestamp.from(occurredAt));
      insert.setString(6, key);
      assertEquals(1, insert.executeUpdate(), "each skewed event must insert once");
    }
  }

  static List<Row> readLedgerOrder() throws Exception {
    String sql = "SELECT ledger_sequence, event_id, occurred_at, server_ts FROM audit_event"
        + " ORDER BY " + AuditListQuery.STABLE_ORDER;
    List<Row> rows = new ArrayList<>();
    try (Connection conn = open();
        PreparedStatement query = conn.prepareStatement(sql);
        ResultSet found = query.executeQuery()) {
      while (found.next()) {
        rows.add(new Row(found.getLong(1), found.getString(2),
            found.getTimestamp(3).toInstant(), found.getTimestamp(4).toInstant()));
      }
    }
    return List.copyOf(rows);
  }

  static List<String> mappedIds(List<Row> rows) {
    return rows.stream().map(Row::eventId).toList();
  }

  static boolean isIdentifierAscending(List<Row> rows) {
    List<String> ids = mappedIds(rows);
    List<String> sorted = new ArrayList<>(ids);
    sorted.sort(String::compareTo);
    return ids.equals(sorted);
  }

  static void clearRows() throws Exception {
    try (Connection conn = open();
        Statement stmt = conn.createStatement()) {
      stmt.execute("DELETE FROM audit_event");
    }
  }

  static Connection open() throws SQLException {
    return DriverManager.getConnection(
        MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
  }

  record Row(long sequence, String eventId, Instant occurredAt, Instant serverTs) {}
}
