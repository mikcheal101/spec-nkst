package contrib.service;

import contrib.config.ErrorHandler;
import contrib.domain.ContributionAuditEvent;
import contrib.domain.ContributionAuditEvent.EntityType;
import contrib.repository.ContributionAuditEventRepository;
import contrib.security.ScopeResolver;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;

// Church-scoped audit trail reads for US3/AC3 and FR-015.
@Service
public class AuditTrailService {

  private final ContributionAuditEventRepository repository;

  public AuditTrailService(ContributionAuditEventRepository repository) {
    this.repository = Objects.requireNonNull(repository, "repository");
  }

  // Lists the caller church trail newest first with optional exact filters.
  public List<AuditEventView> trail(Map<String, String> filters,
      ScopeResolver.VerifiedCaller caller) {
    Long churchId = churchIdOf(caller);
    Map<String, String> safe = filters == null ? Map.of() : filters;
    EntityType entityType = parseEntityType(safe.get("entity_type"));
    String action = parsedAction(safe.get("action"));
    Instant from = parseInstant(safe.get("from"), "from");
    Instant to = parseInstant(safe.get("to"), "to");
    return repository.search(churchId, entityType, action, from, to).stream()
        .map(AuditEventView::of).toList();
  }

  // One safe audit row. It carries no church id and no secret field.
  public record AuditEventView(Long id, String actorId, String action,
      EntityType entityType, Long entityId, String reasonCode, Instant occurredAt) {

    // Presents one stored fact with the documented field set only.
    static AuditEventView of(ContributionAuditEvent event) {
      return new AuditEventView(event.getId(), event.getActorId(), event.getAction(),
          event.getEntityType(), event.getEntityId(), event.getReasonCode(),
          event.getOccurredAt());
    }
  }

  // Resolves the caller church via ScopeResolver, fail-closed to 403.
  private Long churchIdOf(ScopeResolver.VerifiedCaller caller) {
    try {
      return Long.valueOf(ScopeResolver.resolveChurchScope(caller));
    } catch (ScopeResolver.ScopeDeniedException | NumberFormatException ex) {
      throw new ErrorHandler.ScopeDeniedException();
    }
  }

  // Parses the entity type filter. Blank means unfiltered.
  private EntityType parseEntityType(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    try {
      return EntityType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new ErrorHandler.ValidationFailedException("entity_type");
    }
  }

  // Trims the action filter. Blank means unfiltered.
  private String parsedAction(String raw) {
    return raw == null || raw.isBlank() ? null : raw.trim();
  }

  // Parses one ISO-8601 instant filter. Blank means unbounded.
  private Instant parseInstant(String raw, String field) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    try {
      return Instant.parse(raw.trim());
    } catch (DateTimeException ex) {
      throw new ErrorHandler.ValidationFailedException(field);
    }
  }
}
