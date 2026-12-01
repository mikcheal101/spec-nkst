package com.mikkytrionze.churchmanagement.search.application.service;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.search.application.SearchDocumentFactory;
import com.mikkytrionze.churchmanagement.search.application.SearchIndexEnqueuedEvent;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchIndexEventType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchOutboxStatus;
import com.mikkytrionze.churchmanagement.search.infrastructure.config.SearchProperties;
import com.mikkytrionze.churchmanagement.search.infrastructure.fallback.SearchGatewayRouter;
import com.mikkytrionze.churchmanagement.search.infrastructure.observability.SearchMetrics;
import com.mikkytrionze.churchmanagement.search.infrastructure.persistence.SearchIndexOutboxEvent;
import com.mikkytrionze.churchmanagement.search.infrastructure.persistence.SearchIndexOutboxRepository;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/** T064/T065 - durable outbox dispatcher with claim, backoff, and terminal-failure handling. */
@Slf4j
@Component
public class SearchOutboxDispatcher {

    /**
     * Interactive dispatch is handed to a dedicated daemon thread so that Elasticsearch's
     * {@code refresh=wait_for} (up to the 1 s refresh interval) never becomes part of the
     * governed mutation's HTTP latency. The durable outbox row is already committed, so a
     * crash or timeout simply leaves it for the scheduled worker to retry. The executor is
     * lazy and per dispatcher instance, so test contexts never share a worker.
     */
    private volatile java.util.concurrent.Executor interactiveDispatch;

    private java.util.concurrent.Executor interactiveDispatch() {
        if (interactiveDispatch == null) {
            synchronized (this) {
                if (interactiveDispatch == null) {
                    interactiveDispatch = java.util.concurrent.Executors.newSingleThreadExecutor(runnable -> {
                        Thread thread = new Thread(runnable, "search-outbox-interactive");
                        thread.setDaemon(true);
                        return thread;
                    });
                }
            }
        }
        return interactiveDispatch;
    }

    private final SearchIndexOutboxRepository repository;
    private final SearchDocumentFactory documentFactory;
    private final SearchGatewayRouter gateway;
    private final SearchProperties properties;
    private final SearchOutboxLease lease;
    private final SearchMetrics metrics;
    private final ChurchRepository churchRepository;
    private final MemberRepository memberRepository;
    private final TransactionTemplate requiresNew;

    public SearchOutboxDispatcher(SearchIndexOutboxRepository repository,
                                  SearchDocumentFactory documentFactory,
                                  SearchGatewayRouter gateway,
                                  SearchProperties properties,
                                  SearchOutboxLease lease,
                                  SearchMetrics metrics,
                                  ChurchRepository churchRepository,
                                  MemberRepository memberRepository,
                                  PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.documentFactory = documentFactory;
        this.gateway = gateway;
        this.properties = properties;
        this.lease = lease;
        this.metrics = metrics;
        this.churchRepository = churchRepository;
        this.memberRepository = memberRepository;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void afterCommit(SearchIndexEnqueuedEvent event) {
        interactiveDispatch().execute(this::dispatchPending);
    }

    @Scheduled(fixedDelayString = "${search.outbox.poll-ms:1000}")
    public void scheduledDispatch() {
        dispatchPending();
    }

    public void dispatchPending() {
        try {
            Instant now = Instant.now();
            requiresNew.executeWithoutResult(status -> repository.reclaimExpired(lease.expiry(properties)));
            List<SearchIndexOutboxEvent> rows = requiresNew.execute(status ->
                    repository.findNextEligible(now, properties.getOutbox().getBatchSize()));
            if (rows == null || rows.isEmpty()) {
                metrics.recordOutboxPending(repository.countByStatus(SearchOutboxStatus.PENDING));
                return;
            }
            for (SearchIndexOutboxEvent row : rows) {
                dispatch(row.getId());
            }
            metrics.recordOutboxPending(repository.countByStatus(SearchOutboxStatus.PENDING));
        } catch (RuntimeException exception) {
            log.warn("Search outbox dispatch cycle failed: {}", exception.getMessage());
        }
    }

    private void dispatch(Long id) {
        Integer claimed = requiresNew.execute(status ->
                repository.claim(id, lease.workerId(), Instant.now()));
        if (claimed == null || claimed == 0) {
            return;
        }
        SearchIndexOutboxEvent row = requiresNew.execute(status -> repository.findById(id).orElse(null));
        if (row == null) {
            return;
        }
        try {
            if (row.getEventType() == SearchIndexEventType.DELETE) {
                gateway.delete(row.getEntityType(), row.getEntityId(), row.getDocumentVersion());
            } else {
                upsert(row);
            }
            requiresNew.executeWithoutResult(status -> repository.finalizeSent(id, Instant.now()));
        } catch (RuntimeException exception) {
            handleFailure(row, exception);
        }
    }

    private void upsert(SearchIndexOutboxEvent row) {
        if (row.getEntityType() == SearchEntityType.CHURCH) {
            Church church = churchRepository.findById(row.getEntityId()).orElse(null);
            if (church == null || church.isDeleted()) {
                gateway.delete(row.getEntityType(), row.getEntityId(), row.getDocumentVersion());
                return;
            }
            gateway.upsert(documentFactory.church(church, row.getDocumentVersion()));
            return;
        }
        Member member = memberRepository.findById(row.getEntityId()).orElse(null);
        if (member == null || member.isDeleted()) {
            gateway.delete(row.getEntityType(), row.getEntityId(), row.getDocumentVersion());
            return;
        }
        gateway.upsert(documentFactory.member(member, row.getDocumentVersion()));
    }

    private void handleFailure(SearchIndexOutboxEvent row, RuntimeException exception) {
        boolean staleVersion = exception.getMessage() != null
                && exception.getMessage().contains("version_conflict_engine_exception");
        if (staleVersion) {
            requiresNew.executeWithoutResult(status -> repository.finalizeSent(row.getId(), Instant.now()));
            log.debug("Search outbox row {} was a stale-version no-op", row.getId());
            return;
        }
        int attempts = (row.getAttempts() == null ? 0 : row.getAttempts()) + 1;
        if (attempts >= properties.getOutbox().getMaxAttempts()) {
            requiresNew.executeWithoutResult(status -> repository.finalizeFailure(
                    row.getId(), SearchOutboxStatus.FAILED.name(), attempts, null, trim(exception.getMessage())));
            metrics.recordDispatchTerminal();
            log.error("Search outbox row {} exhausted {} attempts: {}",
                    row.getId(), attempts, exception.getMessage());
            return;
        }
        long baseSeconds = Math.min(300L, (long) Math.pow(2, attempts));
        long jitter = (long) (baseSeconds * 0.2);
        long delay = baseSeconds + ThreadLocalRandom.current().nextLong(-jitter, jitter + 1);
        Instant nextAttempt = Instant.now().plusSeconds(Math.max(1L, delay));
        requiresNew.executeWithoutResult(status -> repository.finalizeFailure(
                row.getId(), SearchOutboxStatus.PENDING.name(), attempts, nextAttempt, trim(exception.getMessage())));
        metrics.recordDispatchFailure();
    }

    private String trim(String message) {
        if (message == null) {
            return "unknown dispatch failure";
        }
        return message.length() <= 512 ? message : message.substring(0, 512);
    }
}
