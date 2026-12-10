package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;
import ledger.domain.AuditEvent;
import ledger.repository.AuditListQuery;
import ledger.repository.ScopedAuditQuery;
import ledger.security.ScopeResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AuditListQueryTest {

  private ScopedAuditQuery scoped;
  private AuditListQuery query;
  private ScopeResolver.VerifiedCaller caller;

  @BeforeEach
  void setUp() {
    scoped = mock(ScopedAuditQuery.class);
    query = new AuditListQuery(scoped);
    caller = new ScopeResolver.VerifiedCaller("subject-1", Set.of("7"), true);
  }

  @Test
  void stableOrderMatchesLedgerSequenceThenEventId() {
    assertEquals("ledger_sequence ASC, event_id ASC", AuditListQuery.STABLE_ORDER);
  }

  @Test
  void listDelegatesWithSameFiltersOffsetLimit() {
    ScopedAuditQuery.Filters filters = emptyFilters();
    List<AuditEvent> expected = List.of(mock(AuditEvent.class));
    when(scoped.list(caller, filters, 10, 25)).thenReturn(expected);

    List<AuditEvent> result = query.list(caller, filters, 10, 25);

    assertSame(expected, result);
    verify(scoped).list(caller, filters, 10, 25);
  }

  @Test
  void countDelegatesWithSameFilters() {
    ScopedAuditQuery.Filters filters = emptyFilters();
    when(scoped.count(caller, filters)).thenReturn(42L);

    assertEquals(42L, query.count(caller, filters));
    verify(scoped).count(caller, filters);
  }

  @Test
  void pageUsesSingleFilterSetForListAndCount() {
    ScopedAuditQuery.Filters filters = emptyFilters();
    List<AuditEvent> items = List.of(mock(AuditEvent.class), mock(AuditEvent.class));
    when(scoped.list(caller, filters, 0, 20)).thenReturn(items);
    when(scoped.count(caller, filters)).thenReturn(2L);

    AuditListQuery.Page page = query.page(caller, filters, 0, 20);

    assertEquals(items, page.items());
    assertEquals(2L, page.total());

    ArgumentCaptor<ScopedAuditQuery.Filters> listFilters = ArgumentCaptor
        .forClass(ScopedAuditQuery.Filters.class);
    ArgumentCaptor<ScopedAuditQuery.Filters> countFilters = ArgumentCaptor
        .forClass(ScopedAuditQuery.Filters.class);
    verify(scoped).list(org.mockito.ArgumentMatchers.eq(caller),
        listFilters.capture(),
        org.mockito.ArgumentMatchers.eq(0),
        org.mockito.ArgumentMatchers.eq(20));
    verify(scoped).count(org.mockito.ArgumentMatchers.eq(caller), countFilters.capture());
    assertSame(listFilters.getValue(), countFilters.getValue());
    assertSame(filters, listFilters.getValue());
  }

  @Test
  void pageWithNullFiltersPassesNullToBoth() {
    when(scoped.list(caller, null, 0, 10)).thenReturn(List.of());
    when(scoped.count(caller, null)).thenReturn(0L);

    AuditListQuery.Page page = query.page(caller, null, 0, 10);

    assertEquals(List.of(), page.items());
    assertEquals(0L, page.total());
    verify(scoped).list(caller, null, 0, 10);
    verify(scoped).count(caller, null);
  }

  @Test
  void limitPassthroughLeavesClampToDelegate() {
    assertEquals(100, ScopedAuditQuery.MAX_LIMIT);
    ScopedAuditQuery.Filters filters = emptyFilters();
    when(scoped.list(caller, filters, 0, 500)).thenReturn(List.of());

    query.list(caller, filters, 0, 500);

    verify(scoped).list(caller, filters, 0, 500);
  }

  private static ScopedAuditQuery.Filters emptyFilters() {
    return new ScopedAuditQuery.Filters(null, null, null, null, null, null,
        null, null, null, null);
  }
}
