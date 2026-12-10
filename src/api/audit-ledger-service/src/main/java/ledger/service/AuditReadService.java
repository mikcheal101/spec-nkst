package ledger.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import ledger.config.ErrorHandler;
import ledger.domain.AuditEvent;
import ledger.repository.ScopedAuditQuery;
import ledger.security.ScopeResolver;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Scoped read path with redacted output. Denial precedes every query. */
@Service
public final class AuditReadService {

  static final int MAX_PAGE_SIZE = 100;
  static final int DEFAULT_PAGE_SIZE = 20;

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
    String subject = AuditReadGuard.verifiedSubject(caller);
    String scope = AuditReadGuard.scopeOf(caller);
    ScopeResolver.VerifiedCaller single = AuditReadGuard.singleChurch(subject, scope);
    return presenter.snakeCase(scoped.findByEventIdInScope(single, id)
        .map(egress::fromEvent).orElseThrow(EventNotFoundException::new));
  }

  public JsonNode list(Map<String, String> filters, ScopeResolver.VerifiedCaller caller) {
    requireWiring();
    String subject = AuditReadGuard.verifiedSubject(caller);
    String scope = AuditReadGuard.scopeOf(caller);
    Map<String, String> query = filters == null ? Map.of() : filters;
    String requested = AuditReadGuard.requestedChurch(query);
    if (requested != null && !requested.equals(scope)) {
      throw new ErrorHandler.ScopeDeniedException();
    }
    int[] window = windowOf(query);
    ScopeResolver.VerifiedCaller single = AuditReadGuard.singleChurch(subject, scope);
    ScopedAuditQuery.Filters parsed = parsedFilters(query);
    List<JsonNode> items = scoped.list(single, parsed, window[2], window[1]).stream()
        .map(item -> presenter.snakeCase(egress.fromEvent(item))).toList();
    return presenter.pageOf(items, scoped.count(single, parsed), window[0], window[1]);
  }

  public JsonNode readByIdAsSuperAdmin(String eventId, String superAdminId) {
    requireWiring();
    UUID id = AuditReadGuard.eventUuid(eventId);
    SuperAdminGrantStore.SuperAdminGrant grant =
        grants.requireGrant(AuditReadGuard.subjectOf(superAdminId), null);
    for (String church : grant.churchIds()) {
      var found = scoped.findByEventIdInScope(
          AuditReadGuard.singleChurch(grant.superAdminId(), church), id);
      if (found.isPresent()) {
        return presenter.snakeCase(egress.fromEvent(found.get()));
      }
    }
    throw new EventNotFoundException();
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

  private int[] windowOf(Map<String, String> query) {
    Integer page = parsed(query, "page", Integer::valueOf);
    Integer size = parsed(query, "size", Integer::valueOf);
    if (page != null && page < 1) {
      throw new ErrorHandler.ValidationFailedException("page");
    }
    if (size != null && size < 1) {
      throw new ErrorHandler.ValidationFailedException("size");
    }
    int safeSize = size == null ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
    int safePage = page == null ? 1 : page;
    int offset = (int) Math.min((long) (safePage - 1) * safeSize, Integer.MAX_VALUE);
    return new int[] {safePage, safeSize, offset};
  }

  private void requireWiring() {
    if (scoped == null || egress == null) {
      throw new ErrorHandler.RetryableFaultException();
    }
  }
}
