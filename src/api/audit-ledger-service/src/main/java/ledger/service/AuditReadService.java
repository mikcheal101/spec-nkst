package ledger.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import ledger.config.ErrorHandler;
import ledger.controller.AuditPagePolicy;
import ledger.domain.AuditEvent;
import ledger.repository.ScopedAuditQuery;
import ledger.security.ScopeResolver;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Scoped read path with redacted output. Denial precedes every query. */
@Service
public final class AuditReadService {

  // Cursor pagination is not part of the read contract. Offset/page resolved
  // by AuditPagePolicy is the single paging mechanism, so cursor-shaped
  // params fail closed with 400 instead of being silently ignored.
  private static final Set<String> REJECTED_CURSOR_KEYS =
      Set.of("cursor", "after_sequence", "afterSequence");

  private final ScopedAuditQuery scoped;
  private final RedactionEgressHook egress;
  private final SuperAdminGrantStore grants;
  private final AuditReadPresenter presenter;

  public static final class EventNotFoundException extends RuntimeException {
    public EventNotFoundException() {
      super("unknown event in scope");
    }

    public int statusCode() { return 404; }
  }

  @Autowired
  public AuditReadService(ScopedAuditQuery scoped, RedactionEgressHook egress,
      ObjectMapper mapper) {
    this.scoped = scoped;
    this.egress = egress;
    this.grants = new SuperAdminGrantStore();
    this.presenter = new AuditReadPresenter(Objects.requireNonNull(mapper, "mapper"));
  }

  public AuditReadService(ObjectMapper mapper) {
    this(null, null, mapper);
  }

  public void issueGrant(SuperAdminGrantStore.SuperAdminGrant grant) {
    grants.issueGrant(grant);
  }

  public JsonNode readById(String eventId, String subject) {
    return readById(eventId, AuditReadGuard.unverified(subject));
  }

  public JsonNode list(Map<String, String> filters, String subject) {
    return list(filters, AuditReadGuard.unverified(subject));
  }

  public JsonNode readById(String eventId, ScopeResolver.VerifiedCaller caller) {
    requireWiring();
    UUID id = AuditReadGuard.eventUuid(eventId);
    return presenter.snakeCase(scoped.findByEventIdInScope(
        AuditReadGuard.verifiedSubtree(caller), id)
        .map(egress::fromEvent).orElseThrow(EventNotFoundException::new));
  }

  public JsonNode list(Map<String, String> filters, ScopeResolver.VerifiedCaller caller) {
    requireWiring();
    ScopeResolver.VerifiedCaller subtree = AuditReadGuard.verifiedSubtree(caller);
    Map<String, String> query = filters == null ? Map.of() : filters;
    String requested = AuditReadGuard.requestedChurch(query);
    if (requested != null && !subtree.churchIds().contains(requested)) {
      throw new ErrorHandler.ScopeDeniedException();
    }
    int[] window = windowOf(query);
    ScopedAuditQuery.Filters parsed = parsedFilters(query);
    List<JsonNode> items = deduplicateByEventId(scoped.list(subtree, parsed, window[2], window[1]))
        .stream().map(item -> presenter.snakeCase(egress.fromEvent(item))).toList();
    return presenter.pageOf(items, scoped.count(subtree, parsed), window[0], window[1]);
  }

  // One entry per event id. The first entry wins and ledger order is kept.
  // The page total stays the exact scoped COUNT, not the deduplicated size.
  private List<AuditEvent> deduplicateByEventId(List<AuditEvent> events) {
    if (events == null || events.isEmpty()) {
      return List.of();
    }
    Map<UUID, AuditEvent> unique = new LinkedHashMap<>();
    for (AuditEvent event : events) {
      if (event != null) {
        unique.putIfAbsent(event.getEventId(), event);
      }
    }
    return List.copyOf(unique.values());
  }

  // Probes the full grant cover set before returning. Every granted church
  // is queried even after a hit, so response timing does not reveal which
  // church owns the event.
  public JsonNode readByIdAsSuperAdmin(String eventId, String superAdminId) {
    requireWiring();
    UUID id = AuditReadGuard.eventUuid(eventId);
    SuperAdminGrantStore.SuperAdminGrant grant =
        grants.requireGrant(AuditReadGuard.subjectOf(superAdminId), null);
    AuditEvent found = null;
    for (String church : grant.churchIds()) {
      Optional<AuditEvent> hit = scoped.findByEventIdInScope(
          AuditReadGuard.singleChurch(grant.superAdminId(), church), id);
      if (found == null && hit.isPresent()) {
        found = hit.get();
      }
    }
    if (found == null) {
      throw new EventNotFoundException();
    }
    return presenter.snakeCase(egress.fromEvent(found));
  }

  public JsonNode listAsSuperAdmin(Map<String, String> filters, String superAdminId) {
    requireWiring();
    String admin = AuditReadGuard.subjectOf(superAdminId);
    Map<String, String> query = filters == null ? Map.of() : filters;
    String requested = AuditReadGuard.requestedChurch(query);
    if (requested == null) {
      throw new ErrorHandler.ScopeDeniedException();
    }
    AuditReadGuard.churchNumber(requested);
    grants.requireGrant(admin, Set.of(requested));
    return list(query, AuditReadGuard.singleChurch(admin, requested));
  }

  private ScopedAuditQuery.Filters parsedFilters(Map<String, String> query) {
    rejectCursorParams(query);
    Instant from = parsed(query, "from", Instant::parse);
    Instant to = parsed(query, "to", Instant::parse);
    if (from != null && to != null && from.isAfter(to)) {
      throw new ErrorHandler.ValidationFailedException("to");
    }
    return new ScopedAuditQuery.Filters(parsed(query, "actor_id", Function.identity()),
        parsed(query, "target_type", v -> AuditEvent.TargetType.valueOf(v.toUpperCase())),
        parsed(query, "target_id", Function.identity()),
        parsed(query, "category", v -> AuditEvent.Category.valueOf(v.toUpperCase())),
        parsed(query, "action", Function.identity()),
        parsed(query, "outcome", v -> AuditEvent.Outcome.valueOf(v.toUpperCase())),
        parsed(query, "correlation_id", UUID::fromString), from, to, null);
  }

  private <T> T parsed(Map<String, String> query, String key, Function<String, T> parse) {
    String raw = query.get(key);
    if (raw == null || raw.isBlank()) {
      return null;
    }
    try {
      return parse.apply(raw.trim());
    } catch (RuntimeException ex) {
      throw new ErrorHandler.ValidationFailedException(key);
    }
  }

  // Single paging policy lives in AuditPagePolicy.resolve: 400 on page/size
  // below one, clamp to 100 above the maximum, defaults otherwise.
  private int[] windowOf(Map<String, String> query) {
    Integer page = parsed(query, "page", Integer::valueOf);
    Integer size = parsed(query, "size", Integer::valueOf);
    AuditPagePolicy.PageWindow window = AuditPagePolicy.resolve(page, size);
    return new int[] {window.page(), window.size(), window.offset()};
  }

  // Cursor pagination is unsupported, so cursor-shaped params fail closed
  // with 400 instead of being silently dropped while afterSequence stays null.
  private void rejectCursorParams(Map<String, String> query) {
    for (String key : REJECTED_CURSOR_KEYS) {
      if (query.containsKey(key)) {
        throw new ErrorHandler.ValidationFailedException(key);
      }
    }
  }

  private void requireWiring() {
    if (scoped == null || egress == null) {
      throw new ErrorHandler.RetryableFaultException();
    }
  }
}
