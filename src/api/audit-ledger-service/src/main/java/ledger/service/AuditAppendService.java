package ledger.service;

import jakarta.annotation.PostConstruct;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import ledger.config.ErrorHandler;
import ledger.domain.AuditEvent;
import ledger.domain.LedgerClock;
import ledger.repository.AuditEventRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

@Service
public class AuditAppendService {
  public static final String GENESIS = "GENESIS";
  private final AuditEventRepository events;
  private final LedgerClock clock;
  private final ObjectMapper mapper = new ObjectMapper();
  private volatile String head;
  private volatile boolean initialized;
  public record AppendCommand(UUID eventId, Long churchId, String producerName, String eventType, String actorId, String actorRole, String actorScope, AuditEvent.TargetType targetType, String targetId, AuditEvent.Category category, String action, String sourceService, UUID correlationId, AuditEvent.Outcome outcome, Instant occurredAt, Integer schemaVersion, String idempotencyKey, String beforeJson, String afterJson) {
  }
  public record AppendResult(AuditEvent event, boolean created) {
  }
  public record AppendOutcome(JsonNode payload, boolean duplicate) {
  }
  public AuditAppendService(AuditEventRepository events) {
    this(events, new LedgerClock());
  }
  @Autowired
  public AuditAppendService(AuditEventRepository events, LedgerClock clock) {
    this.events = Objects.requireNonNull(events, "events");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.head = GENESIS;
  }
  @Transactional
  public synchronized AppendResult append(final AppendCommand cmd) {
    require(cmd);
    requireInitialized();
    UUID id = cmd.eventId() == null ? UUID.randomUUID() : cmd.eventId();
    String key = cmd.idempotencyKey().trim();
    var byKey = events.findByIdempotencyKey(key);
    if (byKey.isPresent()) {
      return new AppendResult(byKey.get(), false);
    }
    if (events.findByEventId(id).isPresent()) {
      throw new ErrorHandler.EventIdConflictException();
    }
    String prior = head;
    AuditEvent draft = buildEvent(cmd, id, clock.now(), key, prior, null);
    String hash = IntegrityVerifier.chainHash(prior, draft);
    AuditEvent stored;
    try {
      stored = events.save(buildEvent(cmd, id, draft.getServerTs(), key, prior, hash));
    } catch (DataIntegrityViolationException conflict) {
      AuditEvent raced = new IdempotencyService(events).resolveRace(key, conflict);
      return new AppendResult(raced, false);
    }
    head = hash;
    return new AppendResult(stored, true);
  }
  @Transactional
  public AppendOutcome append(JsonNode body, String idempotencyKey, String subject) {
    if (body == null || body.isNull()) throw new ErrorHandler.ValidationFailedException("body");
    if (blank(idempotencyKey)) throw new ErrorHandler.ValidationFailedException("Idempotency-Key");
    AppendResult result = append(commandFrom(body, idempotencyKey.trim(), subject));
    AuditEvent stored = result.event();
    ObjectNode out = mapper.createObjectNode();
    out.put("event_id", stored.getEventId().toString());
    out.put("idempotency_key", stored.getIdempotencyKey());
    out.put("server_ts", stored.getServerTs().toString());
    out.put("event_hash", stored.getEventHash());
    return new AppendOutcome(out, !result.created());
  }
  public String lastHash() {
    return head;
  }
  public synchronized void restore(final String stored) {
    if (GENESIS.equals(head) && stored != null && !stored.isBlank()) {
      head = stored;
    }
  }
  // Loads the chain head and clock at startup. Production calls this via
  // PostConstruct; direct construction stays uninitialized until init runs.
  @PostConstruct
  public synchronized void initializeChain() {
    Optional<AuditEvent> latest = events.findTopByOrderByLedgerSequenceDesc();
    if (latest.isPresent()) {
      head = latest.get().getEventHash();
      clock.restore(latest.get().getServerTs());
    } else {
      head = GENESIS;
    }
    initialized = true;
  }
  // Alias for initializeChain. Tests and operators use this short name.
  public synchronized void init() {
    initializeChain();
  }
  // Refuses appends before init so a restart never forks from GENESIS.
  // Maps to RETRYABLE_FAULT (503): the caller retries after startup.
  private void requireInitialized() {
    if (!initialized) {
      throw new ErrorHandler.RetryableFaultException();
    }
  }
  // Builds one ledger row. Hash stays with IntegrityVerifier only.
  private AuditEvent buildEvent(final AppendCommand cmd, final UUID id,
      final Instant serverTs, final String key, final String prior,
      final String hash) {
    return new AuditEvent(id, serverTs, cmd.occurredAt(), cmd.churchId(),
        cmd.producerName(), cmd.eventType(), cmd.actorId(), cmd.actorRole(),
        cmd.actorScope(), cmd.targetType(), cmd.targetId(), cmd.category(),
        cmd.action(), cmd.sourceService(), cmd.correlationId(), cmd.outcome(),
        cmd.schemaVersion(), key, cmd.beforeJson(), cmd.afterJson(), prior,
        hash);
  }
  private AppendCommand commandFrom(JsonNode body, String key, String subject) {
    try {
      UUID id = body.hasNonNull("event_id") ? UUID.fromString(body.path("event_id").asText().trim()) : null;
      UUID corr = body.hasNonNull("correlation_id") ? UUID.fromString(body.path("correlation_id").asText().trim()) : UUID.randomUUID();
      Long church = body.hasNonNull("church_id") ? body.path("church_id").asLong() : null;
      Integer version = body.hasNonNull("event_schema_version") ? body.path("event_schema_version").asInt() : null;
      AuditEvent.TargetType tt = body.hasNonNull("target_type") ? AuditEvent.TargetType.valueOf(body.path("target_type").asText().trim().toUpperCase()) : null;
      AuditEvent.Category cat = body.hasNonNull("category") ? AuditEvent.Category.valueOf(body.path("category").asText().trim().toUpperCase()) : null;
      AuditEvent.Outcome out = body.hasNonNull("outcome") ? AuditEvent.Outcome.valueOf(body.path("outcome").asText().trim().toUpperCase()) : null;
      Instant occurred = body.hasNonNull("occurred_at") ? Instant.parse(body.path("occurred_at").asText().trim()) : null;
      String producer = body.hasNonNull("producer") ? body.path("producer").asText().trim() : subject;
      String source = body.hasNonNull("source_service") ? body.path("source_service").asText().trim() : producer;
      String eventType = body.hasNonNull("event_type") ? body.path("event_type").asText().trim() : "";
      String action = body.hasNonNull("action") ? body.path("action").asText().trim() : eventType;
      JsonNode payload = body.path("payload");
      if (payload.isMissingNode() || payload.isNull()) throw new ErrorHandler.ValidationFailedException("payload");
      String before = payload.hasNonNull("before") ? payload.path("before").toString() : null;
      String after = payload.path("after").isMissingNode() ? payload.toString() : payload.path("after").toString();
      return new AppendCommand(id, church, producer, eventType, req(body, "actor_id"), req(body, "actor_role"), req(body, "actor_scope"), tt, req(body, "target_id"), cat, action.isEmpty() ? null : action, blank(source) ? null : source, corr, out, occurred, version, key, before, after);
    } catch (IllegalArgumentException | java.time.DateTimeException ex) {
      throw new ErrorHandler.ValidationFailedException("body");
    }
  }
  private void require(AppendCommand cmd) {
    if (cmd == null) throw new ErrorHandler.ValidationFailedException("request");
    if (cmd.churchId() == null) throw new ErrorHandler.ValidationFailedException("churchId");
    if (blank(cmd.producerName())) throw new ErrorHandler.ValidationFailedException("producer");
    if (blank(cmd.eventType())) throw new ErrorHandler.ValidationFailedException("eventType");
    if (blank(cmd.actorId())) throw new ErrorHandler.ValidationFailedException("actorId");
    if (blank(cmd.actorRole())) throw new ErrorHandler.ValidationFailedException("actorRole");
    if (blank(cmd.actorScope())) throw new ErrorHandler.ValidationFailedException("actorScope");
    if (cmd.targetType() == null) throw new ErrorHandler.ValidationFailedException("targetType");
    if (blank(cmd.targetId())) throw new ErrorHandler.ValidationFailedException("targetId");
    if (cmd.category() == null) throw new ErrorHandler.ValidationFailedException("category");
    if (blank(cmd.action())) throw new ErrorHandler.ValidationFailedException("action");
    if (blank(cmd.sourceService())) throw new ErrorHandler.ValidationFailedException("sourceService");
    if (cmd.correlationId() == null) throw new ErrorHandler.ValidationFailedException("correlationId");
    if (cmd.outcome() == null) throw new ErrorHandler.ValidationFailedException("outcome");
    if (cmd.occurredAt() == null) throw new ErrorHandler.ValidationFailedException("occurredAt");
    if (cmd.schemaVersion() == null) throw new ErrorHandler.ValidationFailedException("schemaVersion");
    if (blank(cmd.idempotencyKey())) throw new ErrorHandler.ValidationFailedException("idempotencyKey");
  }
  private static String req(final JsonNode body, final String name) {
    String raw = body.path(name).asText(null);
    if (raw == null || raw.trim().isEmpty()) throw new ErrorHandler.ValidationFailedException(name);
    return raw.trim();
  }
  private static boolean blank(String value) {
    return value == null || value.trim().isEmpty();
  }
}
