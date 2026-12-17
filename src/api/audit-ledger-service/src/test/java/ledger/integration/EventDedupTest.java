package ledger.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import ledger.domain.AuditEvent;
import ledger.domain.RedactionService;
import ledger.repository.ScopedAuditQuery;
import ledger.security.ScopeResolver;
import ledger.service.AuditReadService;
import ledger.service.RedactionEgressHook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// T076 [US3]: read results carry one entry per event id (FR-043).
// A repeated event id collapses to its first ledger row. Distinct ids keep
// ledger order. The page total stays the exact scoped COUNT.
@ExtendWith(MockitoExtension.class)
class EventDedupTest {

  @Mock
  private ScopedAuditQuery scoped;

  private final ObjectMapper mapper = new ObjectMapper();

  private AuditReadService service;

  @BeforeEach
  void setUp() {
    RedactionEgressHook egress = new RedactionEgressHook(new RedactionService(mapper), mapper);
    service = new AuditReadService(scoped, egress, mapper);
  }

  @Test
  void duplicateEventIdsCollapseToFirstEntry() {
    UUID repeated = UUID.randomUUID();
    AuditEvent first = event(repeated, 1L, "actor-first");
    AuditEvent second = event(repeated, 2L, "actor-second");
    AuditEvent other = event(UUID.randomUUID(), 3L, "actor-other");
    stub(List.of(first, second, other), 3L);

    JsonNode page = service.list(Map.of(), caller());

    assertEquals(2, page.path("events").size());
    assertEquals(3, page.path("total").asInt(), "total stays the exact COUNT");
    assertEquals("actor-first", page.path("events").get(0).path("actor_id").asText());
    assertEquals(other.getEventId().toString(),
        page.path("events").get(1).path("event_id").asText());
  }

  @Test
  void distinctEventIdsKeepLedgerOrder() {
    AuditEvent one = event(UUID.randomUUID(), 1L, "actor-1");
    AuditEvent two = event(UUID.randomUUID(), 2L, "actor-2");
    stub(List.of(one, two), 2L);

    JsonNode page = service.list(Map.of(), caller());

    assertEquals(2, page.path("events").size());
    assertEquals(one.getEventId().toString(),
        page.path("events").get(0).path("event_id").asText());
    assertEquals(two.getEventId().toString(),
        page.path("events").get(1).path("event_id").asText());
  }

  @Test
  void emptyPageStaysEmpty() {
    stub(List.of(), 0L);

    JsonNode page = service.list(Map.of(), caller());

    assertTrue(page.path("events").isEmpty());
    assertEquals(0, page.path("total").asInt());
  }

  @Test
  void nullPageAndNullEntryAreTolerated() {
    stub(null, 0L);
    assertTrue(service.list(Map.of(), caller()).path("events").isEmpty());

    AuditEvent row = event(UUID.randomUUID(), 1L, "actor-1");
    stub(java.util.Arrays.asList(row, null), 1L);
    assertEquals(1, service.list(Map.of(), caller()).path("events").size());
  }

  private void stub(List<AuditEvent> rows, long total) {
    when(scoped.list(any(ScopeResolver.VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class), anyInt(), anyInt())).thenReturn(rows);
    when(scoped.count(any(ScopeResolver.VerifiedCaller.class),
        any(ScopedAuditQuery.Filters.class))).thenReturn(total);
  }

  private ScopeResolver.VerifiedCaller caller() {
    return new ScopeResolver.VerifiedCaller("alice", Set.of("7"), true);
  }

  private AuditEvent event(UUID id, long sequence, String actorId) {
    Instant now = Instant.parse("2026-01-05T10:00:00Z");
    return new AuditEvent(id, now, now, 7L, "producer", "MEMBER_ROLE_UPDATED",
        actorId, "ADMIN", "7", AuditEvent.TargetType.MEMBER, "target-9",
        AuditEvent.Category.SECURITY, "ROLE_UPDATE", "iam-service", UUID.randomUUID(),
        AuditEvent.Outcome.SUCCESS, 1, "key-" + id, null, "{\"ok\":true}",
        "prior-" + sequence, "hash-" + sequence);
  }
}
