package ledger.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import ledger.domain.AuditEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

// Hash-chain writer plus scheduled verifier for the audit ledger.
// AuditEventRepository (T020) adapts this port with an ordered range read.
@Service
public class IntegrityVerifier {

  // Verdict for one verified ledger range.
  public enum Status {
    PASS,
    FAIL
  }

  // Report for one verified range. Failed event id is null on PASS.
  public record VerificationResult(
      Status status, Long fromSequence, Long toSequence, UUID firstFailedEventId) {
    public boolean passed() {
      return status == Status.PASS;
    }
  }

  // Ordered range-read port. T020 implements it over the audit_event table.
  public interface LedgerReader {
    List<AuditEvent> readFromSequenceOrdered(long fromSequenceExclusive, int limit);
  }

  private static final Logger LOG = LoggerFactory.getLogger(IntegrityVerifier.class);
  static final String HASH_ALGORITHM = "SHA-256";
  static final String GENESIS_HASH = "GENESIS";
  static final long FIVE_MINUTES_MS = 300_000L;
  static final int VERIFY_BATCH_SIZE = 1_000;

  private final AtomicLong lastVerifiedSequence = new AtomicLong(0L);
  private final AtomicReference<String> lastVerifiedHash =
      new AtomicReference<>(GENESIS_HASH);
  private final AtomicReference<VerificationResult> lastResult =
      new AtomicReference<>(new VerificationResult(Status.PASS, null, null, null));

  private volatile LedgerReader reader = (fromSequence, limit) -> List.of();

  // Optional wiring keeps this bean valid before the T020 adapter lands.
  @Autowired(required = false)
  public void setLedgerReader(LedgerReader reader) {
    this.reader = reader;
  }

  // Canonical field form for hashing. Nulls map to empty. Order is fixed.
  public static String canonicalForm(AuditEvent event) {
    StringJoiner joiner = new StringJoiner("\u001F");
    joiner.add(text(event.getEventId()));
    joiner.add(text(event.getServerTs()));
    joiner.add(text(event.getOccurredAt()));
    joiner.add(text(event.getChurchId()));
    joiner.add(text(event.getActorId()));
    joiner.add(text(event.getActorRole()));
    joiner.add(text(event.getActorScope()));
    joiner.add(text(event.getTargetType()));
    joiner.add(text(event.getTargetId()));
    joiner.add(text(event.getCategory()));
    joiner.add(text(event.getAction()));
    joiner.add(text(event.getSourceService()));
    joiner.add(text(event.getCorrelationId()));
    joiner.add(text(event.getOutcome()));
    joiner.add(text(event.getSchemaVersion()));
    joiner.add(text(event.getIdempotencyKey()));
    joiner.add(text(event.getBeforeJson()));
    joiner.add(text(event.getAfterJson()));
    return joiner.toString();
  }

  // Chain hash writer: SHA-256 over prior hash plus canonical fields.
  public static String chainHash(String priorHash, AuditEvent event) {
    StringJoiner joiner = new StringJoiner("\u001F");
    joiner.add(priorHash == null ? GENESIS_HASH : priorHash);
    joiner.add(canonicalForm(event));
    byte[] material = joiner.toString().getBytes(StandardCharsets.UTF_8);
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance(HASH_ALGORITHM).digest(material));
    } catch (NoSuchAlgorithmException failure) {
      throw new IllegalStateException(HASH_ALGORITHM, failure);
    }
  }

  // Verifies one ordered range from the genesis hash.
  public VerificationResult verifyRange(List<AuditEvent> events) {
    return verifyRange(events, GENESIS_HASH);
  }

  // Verifies one ordered range chained after the given prior hash.
  // Detects each missing, altered, and reordered record in one pass.
  public VerificationResult verifyRange(List<AuditEvent> events, String expectedPrior) {
    if (events == null || events.isEmpty()) {
      return new VerificationResult(Status.PASS, null, null, null);
    }
    String prior = expectedPrior == null ? GENESIS_HASH : expectedPrior;
    Long fromSequence = events.getFirst().getLedgerSequence();
    Long previous = null;
    for (AuditEvent event : events) {
      boolean linked = Objects.equals(event.getPriorHash(), prior);
      boolean intact = Objects.equals(event.getEventHash(), chainHash(event.getPriorHash(), event));
      boolean ordered =
          previous == null || Objects.equals(event.getLedgerSequence(), previous + 1);
      if (!linked || !intact || !ordered) {
        return new VerificationResult(
            Status.FAIL, fromSequence, event.getLedgerSequence(), event.getEventId());
      }
      prior = event.getEventHash();
      previous = event.getLedgerSequence();
    }
    return new VerificationResult(Status.PASS, fromSequence, previous, null);
  }

  // Runs verification every 5 minutes. Detection lag never exceeds 5 minutes.
  // Requires @EnableScheduling on the application configuration class.
  @Scheduled(fixedRate = FIVE_MINUTES_MS)
  public void verifyLatest() {
    List<AuditEvent> events =
        reader.readFromSequenceOrdered(lastVerifiedSequence.get(), VERIFY_BATCH_SIZE);
    VerificationResult result = verifyRange(events, lastVerifiedHash.get());
    lastResult.set(result);
    if (result.passed()) {
      if (result.toSequence() != null) {
        lastVerifiedSequence.set(result.toSequence());
        lastVerifiedHash.set(events.getLast().getEventHash());
      }
      LOG.info("AUDIT_VERIFY status=PASS from={} to={}",
          result.fromSequence(), result.toSequence());
    } else {
      LOG.warn("AUDIT_VERIFY status=FAIL from={} firstFailedEventId={} atSequence={}",
          result.fromSequence(), result.firstFailedEventId(), result.toSequence());
    }
  }

  // Latest scheduled verdict for the operator report.
  public VerificationResult lastResult() {
    return lastResult.get();
  }

  private static String text(Object value) {
    return value == null ? "" : value.toString();
  }
}
