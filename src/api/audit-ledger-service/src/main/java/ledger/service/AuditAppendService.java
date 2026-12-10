package ledger.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;
import ledger.config.ErrorHandler;
import ledger.domain.AuditEvent;
import ledger.domain.LedgerClock;
import ledger.repository.AuditEventRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditAppendService {
  public static final String GENESIS = "GENESIS";
  private final AuditEventRepository events;
  private final LedgerClock clock;
  private final ObjectMapper mapper = new ObjectMapper();
  private volatile String head;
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
  public synchronized AppendResult append(AppendCommand cmd) {
    require(cmd);
    UUID id = cmd.eventId() == null ? UUID.randomUUID() : cmd.eventId();
    String key = cmd.idempotencyKey().trim();
    var byKey = events.findByIdempotencyKey(key);
    if (byKey.isPresent()) {
      return new AppendResult(byKey.get(), false);
    }
    if (events.findByEventId(id).isPresent()) {
      throw new ErrorHandler.EventIdConflictException();
    }
    Instant serverTs = clock.now();
    String prior = head;
    String hash = sha256Hex(canonical(id, serverTs, cmd, key, prior));
    AuditEvent saved = events.save(new AuditEvent(id, serverTs, cmd.occurredAt(), cmd.churchId(), cmd.producerName(), cmd.eventType(), cmd.actorId(), cmd.actorRole(), cmd.actorScope(), cmd.targetType(), cmd.targetId(), cmd.category(), cmd.action(), cmd.sourceService(), cmd.correlationId(), cmd.outcome(), cmd.schemaVersion(), key, cmd.beforeJson(), cmd.afterJson(), prior, hash));
    head = hash;
    return new AppendResult(saved, true);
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
  public synchronized void restore(String stored) {
    if (GENESIS.equals(head) && stored != null && !stored.isBlank()) {
      head = stored;
    }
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
  private String canonical(UUID id, Instant serverTs, AppendCommand cmd, String key, String prior) {
    StringBuilder out = new StringBuilder(512);
    out.append(prior).append('|');
    out.append(id).append('|');
    out.append(serverTs).append('|');
    out.append(text(cmd.occurredAt())).append('|');
    out.append(text(cmd.churchId())).append('|');
    out.append(text(cmd.producerName())).append('|');
    out.append(text(cmd.eventType())).append('|');
    out.append(text(cmd.actorId())).append('|');
    out.append(text(cmd.actorRole())).append('|');
    out.append(text(cmd.actorScope())).append('|');
    out.append(text(cmd.targetType())).append('|');
    out.append(text(cmd.targetId())).append('|');
    out.append(text(cmd.category())).append('|');
    out.append(text(cmd.action())).append('|');
    out.append(text(cmd.sourceService())).append('|');
    out.append(text(cmd.correlationId())).append('|');
    out.append(text(cmd.outcome())).append('|');
    out.append(text(cmd.schemaVersion())).append('|');
    out.append(key).append('|');
    out.append(text(cmd.beforeJson())).append('|');
    out.append(text(cmd.afterJson()));
    return out.toString();
  }
  private String sha256Hex(String text) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] raw = digest.digest(text.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(raw);
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException("SHA-256 unavailable", ex);
    }
  }
  private static String req(JsonNode body, String name) {
    String raw = body.path(name).asText(null);
    if (raw == null || raw.trim().isEmpty()) throw new ErrorHandler.ValidationFailedException(name);
    return raw.trim();
  }
  private static boolean blank(String value) {
    return value == null || value.trim().isEmpty();
  }
  private static String text(Object value) {
    return value == null ? "" : value.toString();
  }
}
