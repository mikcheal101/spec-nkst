package ledger.messaging;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Outbox relay for the audit ledger.
 * Publishes after commit only. Sends replay signals only.
 * The signal topic carries routing keys. It carries no event data.
 * Replay reads MySQL fallback_buffer in ledger-intent order.
 */
@Component
public class OutboxRelay {

    static final String REPLAY_SIGNAL_TOPIC = "audit-ledger-replay-signal";

    private static final Logger LOG = LoggerFactory.getLogger(OutboxRelay.class);

    private final KafkaTemplate<String, String> signals;

    public OutboxRelay(KafkaTemplate<String, String> signals) {
        this.signals = signals;
    }

    public void publishAfterCommit(String idempotencyKey, String correlationId) {
        requireKey(idempotencyKey);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(afterCommit(idempotencyKey, correlationId));
            return;
        }
        // Fail closed: sending now could publish before the row commits, so
        // call sites must run inside a @Transactional boundary.
        LOG.warn("OUTBOX_NO_TRANSACTION keyHash={}", idempotencyKey.hashCode());
        throw new IllegalStateException("Outbox publish requires an active transaction");
    }

    public void sendSignal(String idempotencyKey, String correlationId) {
        requireKey(idempotencyKey);
        signals.send(REPLAY_SIGNAL_TOPIC, idempotencyKey, correlationId);
    }

    public int replayOrdered(FallbackSource source, ReplayHandler handler, int limit) {
        int bound = Math.max(1, Math.min(limit, 500));
        List<FallbackEntry> entries = source.readOrdered(bound);
        int delivered = 0;
        for (FallbackEntry entry : entries) {
            if (entry == null || entry.idempotencyKey() == null) {
                continue;
            }
            if (handler.alreadyStored(entry.idempotencyKey())) {
                handler.onDuplicate(entry);
                continue;
            }
            handler.deliver(entry);
            sendSignal(entry.idempotencyKey(), entry.correlationId());
            delivered++;
        }
        return delivered;
    }

    private TransactionSynchronization afterCommit(String idempotencyKey, String correlationId) {
        return new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                sendSignal(idempotencyKey, correlationId);
            }
        };
    }

    private void requireKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("idempotencyKey required");
        }
    }

    public record FallbackEntry(String bufferId, String idempotencyKey, String correlationId) {}

    public interface FallbackSource {
        List<FallbackEntry> readOrdered(int limit);
    }

    public interface ReplayHandler {
        boolean alreadyStored(String idempotencyKey);

        void deliver(FallbackEntry entry);

        default void onDuplicate(FallbackEntry entry) {
        }
    }
}
