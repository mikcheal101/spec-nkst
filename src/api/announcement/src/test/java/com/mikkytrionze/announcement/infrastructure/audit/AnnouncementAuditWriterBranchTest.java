package com.mikkytrionze.announcement.infrastructure.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.announcement.infrastructure.audit.AnnouncementAuditWriter.AuditCommand;
import com.mikkytrionze.announcement.infrastructure.audit.AnnouncementAuditWriter.AuditRecord;
import com.mikkytrionze.announcement.infrastructure.audit.AnnouncementAuditWriter.LedgerForwarder;
import com.mikkytrionze.announcement.infrastructure.audit.AnnouncementAuditWriter.Outcome;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * T199 - audit defaults: missing actor and reason, role serialization, and
 * post-commit delivery with and without a forwarder.
 */
class AnnouncementAuditWriterBranchTest {

    private EntityManager entities;
    private ObjectProvider<LedgerForwarder> forwarders;
    private AnnouncementAuditWriter writer;

    @BeforeEach
    void setUp() {
        entities = mock(EntityManager.class);
        forwarders = mock(ObjectProvider.class);
        writer = new AnnouncementAuditWriter(entities, forwarders);
    }

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private AuditRecord write(Outcome outcome, String actor, String reason, List<String> roles) {
        return writer.write(new AuditCommand(outcome, 1L, 2L, actor, roles, reason, "corr"));
    }

    @Test
    void blankActorBecomesUnknownAndEveryOutcomeHasADefaultReason() {
        assertThat(write(Outcome.CREATED, null, null, null).getReasonCode())
                .isEqualTo("ANNOUNCEMENT_CREATED");
        assertThat(write(Outcome.DUPLICATE, "  ", " ", List.of("ADMIN")).getReasonCode())
                .isEqualTo("IDEMPOTENT_DUPLICATE");
        assertThat(write(Outcome.VALIDATION_FAILED, " actor-1 ", null, List.of()).getReasonCode())
                .isEqualTo("VALIDATION_FAILED");

        assertThat(write(Outcome.CREATED, null, null, null).getActorId()).isEqualTo("unknown");
        assertThat(write(Outcome.CREATED, "  ", null, null).getActorId()).isEqualTo("unknown");
        assertThat(write(Outcome.CREATED, " actor-1 ", null, null).getActorId()).isEqualTo("actor-1");
    }

    @Test
    void persistedRecordCarriesTheExactAuditContract() {
        AuditRecord defaulted = write(Outcome.CREATED, " actor ", null, null);

        verify(entities).persist(defaulted);
        verify(entities).flush();
        assertThat(defaulted.getAction()).isEqualTo("ANNOUNCEMENT_CREATE");
        assertThat(defaulted.getActorId()).isEqualTo("actor");
        assertThat(defaulted.getActorRoles()).isEqualTo("[]");
        assertThat(defaulted.getChurchId()).isEqualTo(2L);
        assertThat(defaulted.getAnnouncementId()).isEqualTo(1L);
        assertThat(defaulted.getCorrelationId()).isEqualTo("corr");
        assertThat(defaulted.getReasonCode()).isEqualTo("ANNOUNCEMENT_CREATED");
        assertThat(defaulted.getOutcome()).isEqualTo(Outcome.CREATED);
        assertThat(defaulted.getOccurredAt()).isNotNull();

        AuditRecord provided = write(Outcome.DUPLICATE, "actor-1", "operator supplied",
                List.of("ADMIN", "MEMBER"));

        verify(entities).persist(provided);
        assertThat(provided.getReasonCode()).isEqualTo("operator supplied");
        assertThat(provided.getActorRoles()).isEqualTo("[\"ADMIN\",\"MEMBER\"]");
    }

    @Test
    void noActiveTransactionSkipsDelivery() {
        LedgerForwarder forwarder = mock(LedgerForwarder.class);
        when(forwarders.getIfAvailable()).thenReturn(forwarder);

        AuditRecord record = write(Outcome.CREATED, "actor", null, null);

        assertThat(record.getOutcome()).isEqualTo(Outcome.CREATED);
        verifyNoInteractions(forwarder);
    }

    @Test
    void afterCommitForwardsThroughTheAvailableForwarder() {
        LedgerForwarder forwarder = mock(LedgerForwarder.class);
        when(forwarders.getIfAvailable()).thenReturn(forwarder);
        TransactionSynchronizationManager.initSynchronization();

        AuditRecord record = write(Outcome.CREATED, "actor", null, null);
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);

        verify(forwarder).forward(record);
    }

    @Test
    void afterCommitWithoutAForwarderStaysPending() {
        when(forwarders.getIfAvailable()).thenReturn(null);
        TransactionSynchronizationManager.initSynchronization();

        write(Outcome.CREATED, "actor", null, null);

        assertThatCode(() -> TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit)).doesNotThrowAnyException();
        verify(forwarders).getIfAvailable();
    }

    @Test
    void aThrowingForwarderNeverEscapesAfterCommit() {
        LedgerForwarder forwarder = mock(LedgerForwarder.class);
        org.mockito.Mockito.doThrow(new IllegalStateException("down"))
                .when(forwarder).forward(org.mockito.ArgumentMatchers.any());
        when(forwarders.getIfAvailable()).thenReturn(forwarder);
        TransactionSynchronizationManager.initSynchronization();

        write(Outcome.CREATED, "actor", null, null);
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);
    }
}
