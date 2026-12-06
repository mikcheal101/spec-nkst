package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.common.infrastructure.config.AuthPolicyConstants;
import com.mikkytrionze.auth.common.infrastructure.observability.CredentialMetrics;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.CredentialBackfillState;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.CredentialBackfillStateRepository;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Bounded, idempotent rollout backfill that flags accounts whose active credential is still the
 * predictable initial value (the canonical phone for member identities, the legacy seeded default
 * for the root super-admin). It compares BCrypt hashes; it never resets, changes, or reveals a
 * password, and a newly generated seed credential is never a match.
 *
 * <p>Each page is its own transaction and progress is persisted in
 * {@code credential_backfill_state}, so a restart resumes rather than rescanning. When a completed
 * job runs again it restarts from cursor 0 and only skips accounts already flagged.</p>
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "auth.backfill.credentials.enabled", havingValue = "true")
public class ExistingCredentialBackfill implements ApplicationRunner {

    public static final String JOB_NAME = "existing-predictable-credentials";
    private static final String ACTOR = "system";

    private final UserRepository userRepository;
    private final CredentialBackfillStateRepository stateRepository;
    private final PasswordEncoder passwordEncoder;
    private final CanonicalUsernameResolver canonicalUsernameResolver;
    private final CredentialAuditService credentialAuditService;
    private final CredentialMetrics credentialMetrics;
    private final TransactionTemplate transactionTemplate;
    private final int pageSize;
    private final int temporaryTtlDays;
    private final String legacyRootPassword;

    public ExistingCredentialBackfill(UserRepository userRepository,
                                      CredentialBackfillStateRepository stateRepository,
                                      PasswordEncoder passwordEncoder,
                                      CanonicalUsernameResolver canonicalUsernameResolver,
                                      CredentialAuditService credentialAuditService,
                                      CredentialMetrics credentialMetrics,
                                      TransactionTemplate transactionTemplate,
                                      @Value("${auth.backfill.credentials.page-size:500}") int pageSize,
                                      @Value("${auth.credentials.temporary-ttl-days:" + AuthPolicyConstants.DEFAULT_TEMPORARY_CREDENTIAL_TTL_DAYS + "}") int temporaryTtlDays,
                                      @Value("${auth.backfill.credentials.legacy-root-default:}")
                                      String legacyRootPassword) {
        this.userRepository = userRepository;
        this.stateRepository = stateRepository;
        this.passwordEncoder = passwordEncoder;
        this.canonicalUsernameResolver = canonicalUsernameResolver;
        this.credentialAuditService = credentialAuditService;
        this.credentialMetrics = credentialMetrics;
        this.transactionTemplate = transactionTemplate;
        this.pageSize = Math.max(1, pageSize);
        this.temporaryTtlDays = temporaryTtlDays;
        // No committed default credential: enabling the backfill without the comparison value
        // would silently stop detecting the legacy root default, so fail fast instead.
        if (legacyRootPassword == null || legacyRootPassword.isBlank()) {
            throw new IllegalStateException(
                    "AUTH_BACKFILL_LEGACY_ROOT_PASSWORD must be set when the credential backfill is enabled");
        }
        this.legacyRootPassword = legacyRootPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        BackfillSummary summary = backfill();
        log.info("Predictable-credential backfill complete. scanned={}, matched={}, skipped={}",
                summary.scanned(), summary.matched(), summary.skipped());
    }

    public BackfillSummary backfill() {
        long cursor = resumeCursor();
        int scanned = 0;
        int matched = 0;
        int skipped = 0;
        boolean hasMore = true;
        while (hasMore) {
            final long pageCursor = cursor;
            PageOutcome outcome = transactionTemplate.execute(status -> processPage(pageCursor));
            if (outcome == null) {
                break;
            }
            scanned += outcome.scanned();
            matched += outcome.matched();
            skipped += outcome.skipped();
            credentialMetrics.backfillScanned(outcome.scanned());
            credentialMetrics.backfillMatched(outcome.matched());
            cursor = outcome.nextCursor();
            hasMore = outcome.hasMore();
        }

        BackfillSummary summary = new BackfillSummary(scanned, matched, skipped);
        credentialAuditService.record(CredentialAuditService.CREDENTIAL_BACKFILL_SUMMARY, null,
                "SUCCESS",
                "scanned=" + summary.scanned() + ",matched=" + summary.matched()
                        + ",skipped=" + summary.skipped(),
                null, ACTOR);
        return summary;
    }

    private long resumeCursor() {
        CredentialBackfillState state = stateRepository.findById(JOB_NAME).orElse(null);
        if (state == null || state.getCompletedAt() != null) {
            return 0L;
        }
        return state.getLastProcessedUserId() == null ? 0L : state.getLastProcessedUserId();
    }

    private PageOutcome processPage(long cursor) {
        CredentialBackfillState state = stateRepository.findById(JOB_NAME)
                .orElseGet(this::newState);
        List<User> page = userRepository.findPageAfter(cursor, PageRequest.of(0, pageSize));

        Instant now = Instant.now();
        int matched = 0;
        int skipped = 0;
        long lastProcessedId = cursor;
        for (User user : page) {
            if (user.getId() != null) {
                lastProcessedId = user.getId();
            }
            if (isPredictableCredential(user)) {
                flag(user, now);
                matched++;
            } else {
                skipped++;
            }
        }

        state.setLastProcessedUserId(lastProcessedId);
        state.setScannedCount(nullSafe(state.getScannedCount()) + page.size());
        state.setMatchedCount(nullSafe(state.getMatchedCount()) + matched);
        state.setUpdatedAt(now);
        boolean hasMore = page.size() >= pageSize;
        state.setCompletedAt(hasMore ? null : now);
        stateRepository.save(state);

        return new PageOutcome(page.size(), matched, skipped, lastProcessedId, hasMore);
    }

    private boolean isPredictableCredential(User user) {
        if (user == null || user.getAccountStatus() != AccountStatus.ACTIVE) {
            return false;
        }
        // Already flagged or already rotated: leave untouched.
        if (user.isMustChangePassword()) {
            return false;
        }
        String hash = user.getPassword();
        if (hash == null || hash.isBlank()) {
            return false;
        }
        String expected = user.isRootSuperAdmin()
                ? legacyRootPassword
                : canonicalUsernameResolver.resolve(user.getUsername());
        if (expected == null || expected.isBlank()) {
            return false;
        }
        try {
            return passwordEncoder.matches(expected, hash);
        } catch (IllegalArgumentException malformedHash) {
            return false;
        }
    }

    private void flag(User user, Instant now) {
        user.setMustChangePassword(true);
        user.setPasswordIssuedAt(now);
        user.setTemporaryPasswordExpiresAt(now.plus(temporaryTtlDays, ChronoUnit.DAYS));
        user.setCredentialStateVersion(user.getCredentialStateVersion() + 1);
        userRepository.save(user);
        credentialAuditService.record(CredentialAuditService.CREDENTIAL_BACKFILL_SUMMARY,
                user.getId(), "SUCCESS", "BACKFILL_MATCHED", null, ACTOR);
    }

    private CredentialBackfillState newState() {
        return CredentialBackfillState.builder()
                .jobName(JOB_NAME)
                .scannedCount(0L)
                .matchedCount(0L)
                .updatedAt(Instant.now())
                .build();
    }

    private long nullSafe(Long value) {
        return value == null ? 0L : value;
    }

    public record BackfillSummary(int scanned, int matched, int skipped) {
    }

    private record PageOutcome(int scanned, int matched, int skipped, long nextCursor,
                               boolean hasMore) {
    }
}
