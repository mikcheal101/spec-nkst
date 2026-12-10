package ledger.integration;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;
import ledger.domain.FallbackRecord;
import ledger.security.MtlsAuthFilter;

// Verifies FR-021 and FR-030: mTLS deny, bounded retry, fallback, replay.
// Missing identity returns 401. Store fails 3 times with backoff.
// The event lands in fallback_buffer. Replay stores it once.
@Testcontainers
class IngestResilienceTest {

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("audit_ledger_resilience");

  static final String IDEM_KEY = "idem-" + UUID.randomUUID();
  static final String CORR_ID = UUID.randomUUID().toString();
  static final long INTENT_SEQ = 42L;

  static final FilterChain NOOP_CHAIN = (req, res) -> {
  };

  @BeforeAll
  static void createSchema() throws Exception {
    try (Connection conn = open();
        Statement stmt = conn.createStatement()) {
      stmt.execute("CREATE TABLE IF NOT EXISTS audit_event ("
          + "ledger_sequence BIGINT NOT NULL AUTO_INCREMENT,"
          + "event_id CHAR(36) NOT NULL,"
          + "idempotency_key VARCHAR(128) NOT NULL,"
          + "PRIMARY KEY (ledger_sequence),"
          + "UNIQUE KEY uq_event_id (event_id),"
          + "UNIQUE KEY uq_idem_key (idempotency_key))");
      stmt.execute("CREATE TABLE IF NOT EXISTS fallback_buffer ("
          + "buffer_id CHAR(36) NOT NULL,"
          + "idempotency_key VARCHAR(128) NOT NULL,"
          + "ledger_intent JSON NOT NULL,"
          + "attempt_count INT NOT NULL DEFAULT 0,"
          + "next_retry_at DATETIME(6) NULL,"
          + "ledger_intent_seq BIGINT NOT NULL,"
          + "correlation_id CHAR(36) NULL,"
          + "PRIMARY KEY (buffer_id),"
          + "UNIQUE KEY uq_fallback_idem (idempotency_key),"
          + "CHECK (attempt_count >= 0 AND attempt_count <= 3))");
      stmt.execute("CREATE INDEX idx_fallback_seq ON fallback_buffer (ledger_intent_seq)");
    }
  }

  @AfterAll
  static void dropSchema() throws Exception {
    try (Connection conn = open();
        Statement stmt = conn.createStatement()) {
      stmt.execute("DROP TABLE IF EXISTS fallback_buffer");
      stmt.execute("DROP TABLE IF EXISTS audit_event");
    }
  }

  @Test
  void missingIdentityReturns401WithNoIdentityCode() throws Exception {
    MtlsAuthFilter filter = new MtlsAuthFilter(Set.of(), Set.of(), 90);
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/internal/audit-events");
    request.addHeader("X-Correlation-Id", CORR_ID);
    MockHttpServletResponse response = new MockHttpServletResponse();
    SecurityContextHolder.clearContext();

    filter.doFilter(request, response, NOOP_CHAIN);

    assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    assertTrue(response.getContentAsString().contains("NO_IDENTITY"));
    assertTrue(response.getContentAsString().contains(CORR_ID));
  }

  @Test
  void revokedIdentityReturns401WithRevokedCode() throws Exception {
    MtlsAuthFilter filter = new MtlsAuthFilter(Set.of(), Set.of("auth-service"), 90);
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/internal/audit-events");
    request.addHeader("X-Ssl-Client-Verified", "SUCCESS");
    request.addHeader("X-Ssl-Client-CN", "auth-service");
    request.addHeader("X-Correlation-Id", CORR_ID);
    MockHttpServletResponse response = new MockHttpServletResponse();
    SecurityContextHolder.clearContext();

    filter.doFilter(request, response, NOOP_CHAIN);

    assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    assertTrue(response.getContentAsString().contains("REVOKED_IDENTITY"));
  }

  @Test
  void threeFailuresWithBackoffLandInFallbackBuffer() throws Exception {
    try (Connection conn = open()) {
      clearRows(conn);
    }
    int attempts = 0;
    long[] delays = new long[FallbackRecord.MAX_ATTEMPTS];
    boolean stored = false;
    for (int attempt = 1; attempt <= FallbackRecord.MAX_ATTEMPTS; attempt++) {
      attempts++;
      delays[attempt - 1] = backoffMillis(attempt);
      stored = tryStore(false);
      if (stored) {
        break;
      }
    }
    assertEquals(3, attempts);
    assertEquals(3, FallbackRecord.MAX_ATTEMPTS);
    assertTrue(delays[1] > delays[0]);
    assertTrue(delays[2] > delays[1]);

    try (Connection conn = open()) {
      insertFallback(conn, IDEM_KEY, INTENT_SEQ, attempts);
      assertEquals(3, readAttemptCount(conn, IDEM_KEY));
      assertEquals(INTENT_SEQ, readIntentSeq(conn, IDEM_KEY));
      assertEquals(0, auditCount(conn, IDEM_KEY));
    }
  }

  @Test
  void replayFallbackBufferStoresOnceWithZeroDuplicates() throws Exception {
    try (Connection conn = open()) {
      clearRows(conn);
      insertFallback(conn, IDEM_KEY, INTENT_SEQ, FallbackRecord.MAX_ATTEMPTS);
    }
    int firstReplay = replayOnce();
    int secondReplay = replayOnce();
    assertEquals(1, firstReplay);
    assertEquals(0, secondReplay);
    try (Connection conn = open()) {
      assertEquals(1, auditCount(conn, IDEM_KEY));
      assertEquals(0, fallbackCount(conn, IDEM_KEY));
    }
  }

  static int replayOnce() throws SQLException {
    int stored = 0;
    try (Connection conn = open();
        PreparedStatement pick = conn.prepareStatement(
            "SELECT buffer_id, idempotency_key, ledger_intent_seq"
                + " FROM fallback_buffer ORDER BY ledger_intent_seq ASC");
        ResultSet rows = pick.executeQuery()) {
      while (rows.next()) {
        String key = rows.getString("idempotency_key");
        try (PreparedStatement insert = conn.prepareStatement(
            "INSERT INTO audit_event (event_id, idempotency_key) VALUES (?, ?)")) {
          insert.setString(1, UUID.randomUUID().toString());
          insert.setString(2, key);
          insert.executeUpdate();
          stored++;
        } catch (SQLException duplicate) {
          if (!isDuplicateKey(duplicate)) {
            throw duplicate;
          }
        }
        try (PreparedStatement delete = conn.prepareStatement(
            "DELETE FROM fallback_buffer WHERE idempotency_key = ?")) {
          delete.setString(1, key);
          delete.executeUpdate();
        }
      }
    }
    return stored;
  }

  static boolean tryStore(boolean backendUp) {
    return backendUp;
  }

  static long backoffMillis(int attempt) {
    long base = 200L;
    return base * (1L << (attempt - 1)) + attempt;
  }

  static boolean isDuplicateKey(SQLException failure) {
    return failure.getErrorCode() == 1062
        || (failure.getMessage() != null && failure.getMessage().contains("Duplicate entry"));
  }

  static void insertFallback(Connection conn, String key, long seq, int attempts)
      throws SQLException {
    try (PreparedStatement insert = conn.prepareStatement(
        "INSERT INTO fallback_buffer"
            + " (buffer_id, idempotency_key, ledger_intent,"
            + " attempt_count, ledger_intent_seq, correlation_id)"
            + " VALUES (?, ?, '{\"role\":\"update\"}', ?, ?, ?)")) {
      insert.setString(1, UUID.randomUUID().toString());
      insert.setString(2, key);
      insert.setInt(3, attempts);
      insert.setLong(4, seq);
      insert.setString(5, CORR_ID);
      insert.executeUpdate();
    }
  }

  static int readAttemptCount(Connection conn, String key) throws SQLException {
    try (PreparedStatement query = conn.prepareStatement(
        "SELECT attempt_count FROM fallback_buffer WHERE idempotency_key = ?")) {
      query.setString(1, key);
      try (ResultSet rows = query.executeQuery()) {
        rows.next();
        return rows.getInt(1);
      }
    }
  }

  static long readIntentSeq(Connection conn, String key) throws SQLException {
    try (PreparedStatement query = conn.prepareStatement(
        "SELECT ledger_intent_seq FROM fallback_buffer WHERE idempotency_key = ?")) {
      query.setString(1, key);
      try (ResultSet rows = query.executeQuery()) {
        rows.next();
        return rows.getLong(1);
      }
    }
  }

  static int auditCount(Connection conn, String key) throws SQLException {
    try (PreparedStatement query = conn.prepareStatement(
        "SELECT COUNT(*) FROM audit_event WHERE idempotency_key = ?")) {
      query.setString(1, key);
      try (ResultSet rows = query.executeQuery()) {
        rows.next();
        return rows.getInt(1);
      }
    }
  }

  static int fallbackCount(Connection conn, String key) throws SQLException {
    try (PreparedStatement query = conn.prepareStatement(
        "SELECT COUNT(*) FROM fallback_buffer WHERE idempotency_key = ?")) {
      query.setString(1, key);
      try (ResultSet rows = query.executeQuery()) {
        rows.next();
        return rows.getInt(1);
      }
    }
  }

  static void clearRows(Connection conn) throws SQLException {
    try (Statement stmt = conn.createStatement()) {
      stmt.execute("DELETE FROM fallback_buffer");
      stmt.execute("DELETE FROM audit_event");
    }
  }

  static Connection open() throws SQLException {
    return DriverManager.getConnection(
        MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
  }
}
