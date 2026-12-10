package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Root;
import java.time.Instant;
import java.util.Set;
import ledger.config.ErrorHandler;
import ledger.domain.AuditEvent;
import ledger.repository.ScopedAuditQuery;
import ledger.security.ScopeResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// Contract test for inverted time ranges. No Spring, no Docker: the query
// must fail with the validation envelope (HTTP 400), never a plain
// IllegalArgumentException that the handler would map to a retryable fault.
class ScopedAuditQueryRangeTest {

  private static final ScopeResolver.VerifiedCaller CALLER =
      new ScopeResolver.VerifiedCaller("admin-a", Set.of("101"), true);

  private ScopedAuditQuery query;

  @BeforeEach
  @SuppressWarnings({"unchecked", "rawtypes"})
  void setUp() {
    EntityManager entities = mock(EntityManager.class);
    CriteriaBuilder builder = mock(CriteriaBuilder.class);
    CriteriaQuery<AuditEvent> listQuery = mock(CriteriaQuery.class);
    CriteriaQuery<Long> countQuery = mock(CriteriaQuery.class);
    Root<AuditEvent> root = mock(Root.class);
    Expression<Long> count = mock(Expression.class);
    when(entities.getCriteriaBuilder()).thenReturn(builder);
    when(builder.createQuery(AuditEvent.class)).thenReturn(listQuery);
    when(builder.createQuery(Long.class)).thenReturn(countQuery);
    when(listQuery.from(AuditEvent.class)).thenReturn(root);
    when(listQuery.select(root)).thenReturn(listQuery);
    when(countQuery.from(AuditEvent.class)).thenReturn(root);
    when(builder.count(any())).thenReturn(count);
    when(countQuery.select(count)).thenReturn(countQuery);
    query = new ScopedAuditQuery(entities);
  }

  @Test
  void listWithInvertedRangeFailsValidationForTo() {
    ErrorHandler.ValidationFailedException failed = assertThrows(
        ErrorHandler.ValidationFailedException.class,
        () -> query.list(CALLER, range(), 0, 10));

    assertEquals("to", failed.fieldName());
  }

  @Test
  void countWithInvertedRangeFailsValidationForTo() {
    ErrorHandler.ValidationFailedException failed = assertThrows(
        ErrorHandler.ValidationFailedException.class,
        () -> query.count(CALLER, range()));

    assertEquals("to", failed.fieldName());
  }

  private static ScopedAuditQuery.Filters range() {
    Instant from = Instant.parse("2026-02-01T00:00:00Z");
    Instant to = Instant.parse("2026-01-01T00:00:00Z");
    return new ScopedAuditQuery.Filters(null, null, null, null, null,
        null, null, from, to, null);
  }
}
