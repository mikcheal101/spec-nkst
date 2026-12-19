package com.mikkytrionze.announcement.infrastructure.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.announcement.TestInfraConfig;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * T077 - the audit outbox forward runs only after the business transaction
 * commits, and a ledger failure can never block or roll back that transaction.
 */
@SpringBootTest(properties = {
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration"
})
@Import(TestInfraConfig.class)
class AuditOutboxAfterCommitTest {

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transactionTemplate;

    private TransactionTemplate requiresNew;

    @BeforeEach
    void setUp() {
        transactionTemplate = new TransactionTemplate(transactionManager);
        requiresNew = new TransactionTemplate(transactionManager);
        requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transactionTemplate.executeWithoutResult(status -> entityManager
                .createQuery("DELETE FROM AnnouncementAuditRecord").executeUpdate());
    }

    @Test
    void forwardRunsOnlyAfterTheBusinessTransactionCommits() {
        RecordingForwarder forwarder = new RecordingForwarder(requiresNew, entityManager, null);
        AnnouncementAuditWriter writer = writerFor(forwarder);

        transactionTemplate.executeWithoutResult(status -> {
            writer.write(command(501L));
            assertThat(forwarder.delivered()).isEmpty();
        });

        assertThat(forwarder.delivered()).hasSize(1);
        assertThat(forwarder.delivered().get(0).getId()).isNotNull();
        // The forwarder could only read the row from a separate transaction
        // once the business commit made it durable.
        assertThat(forwarder.visibleAtDelivery()).containsExactly(1L);
        assertThat(committedRows()).isEqualTo(1L);
    }

    @Test
    void forwardFailureCannotFailTheBusinessTransaction() {
        RecordingForwarder forwarder = new RecordingForwarder(requiresNew, entityManager,
                new IllegalStateException("ledger unavailable"));
        AnnouncementAuditWriter writer = writerFor(forwarder);

        assertThatCode(() -> transactionTemplate
                .executeWithoutResult(status -> writer.write(command(502L))))
                .doesNotThrowAnyException();

        assertThat(forwarder.delivered()).hasSize(1);
        assertThat(committedRows()).isEqualTo(1L);
    }

    @Test
    void rolledBackBusinessTransactionNeverForwards() {
        RecordingForwarder forwarder = new RecordingForwarder(requiresNew, entityManager, null);
        AnnouncementAuditWriter writer = writerFor(forwarder);

        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            writer.write(command(503L));
            throw new IllegalStateException("business failure");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(forwarder.delivered()).isEmpty();
        assertThat(committedRows()).isZero();
    }

    @Test
    void missingForwarderKeepsTheCommittedRowForTheOutboxRelay() {
        AnnouncementAuditWriter writer = writerFor(null);

        transactionTemplate.executeWithoutResult(status -> writer.write(command(504L)));

        assertThat(committedRows()).isEqualTo(1L);
    }

    @SuppressWarnings("unchecked")
    private AnnouncementAuditWriter writerFor(AnnouncementAuditWriter.LedgerForwarder forwarder) {
        ObjectProvider<AnnouncementAuditWriter.LedgerForwarder> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(forwarder);
        return new AnnouncementAuditWriter(entityManager, provider);
    }

    private AnnouncementAuditWriter.AuditCommand command(Long announcementId) {
        return new AnnouncementAuditWriter.AuditCommand(AnnouncementAuditWriter.Outcome.CREATED,
                announcementId, 4L, "actor-7", List.of("ADMIN"), "TEST_REASON",
                "corr-" + announcementId);
    }

    private long committedRows() {
        Long count = transactionTemplate.execute(status -> entityManager
                .createQuery("SELECT COUNT(r) FROM AnnouncementAuditRecord r", Long.class)
                .getSingleResult());
        return count == null ? 0L : count;
    }

    /** Records deliveries and proves the row is committed from a separate transaction. */
    private static final class RecordingForwarder implements AnnouncementAuditWriter.LedgerForwarder {

        private final List<AnnouncementAuditWriter.AuditRecord> delivered = new ArrayList<>();
        private final List<Long> visibleAtDelivery = new ArrayList<>();
        private final TransactionTemplate separateTransaction;
        private final EntityManager entities;
        private final RuntimeException failure;

        RecordingForwarder(TransactionTemplate separateTransaction, EntityManager entities,
                RuntimeException failure) {
            this.separateTransaction = separateTransaction;
            this.entities = entities;
            this.failure = failure;
        }

        @Override
        public void forward(AnnouncementAuditWriter.AuditRecord record) {
            delivered.add(record);
            visibleAtDelivery.add(separateTransaction.execute(status -> entities
                    .createQuery("SELECT COUNT(r) FROM AnnouncementAuditRecord r WHERE r.id = :id", Long.class)
                    .setParameter("id", record.getId())
                    .getSingleResult()));
            if (failure != null) {
                throw failure;
            }
        }

        List<AnnouncementAuditWriter.AuditRecord> delivered() {
            return delivered;
        }

        List<Long> visibleAtDelivery() {
            return visibleAtDelivery;
        }
    }
}
