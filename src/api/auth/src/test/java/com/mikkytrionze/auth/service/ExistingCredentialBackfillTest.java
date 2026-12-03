package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.infrastructure.observability.CredentialMetrics;
import com.mikkytrionze.auth.user.application.service.CanonicalUsernameResolver;
import com.mikkytrionze.auth.user.application.service.CredentialAuditService;
import com.mikkytrionze.auth.user.application.service.ExistingCredentialBackfill;
import com.mikkytrionze.auth.user.application.service.PhoneNumberNormalizer;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.CredentialBackfillState;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.CredentialBackfillStateRepository;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doReturn;

/**
 * T125. The rollout backfill must flag accounts whose credential is still the predictable
 * initial value, without resetting or changing any password, and must be idempotent/resumable.
 */
@ExtendWith(MockitoExtension.class)
class ExistingCredentialBackfillTest {

    private static final int PAGE_SIZE = 2;
    private static final String LEGACY_ROOT_PASSWORD = "ChangeMe!123";

    @Mock UserRepository userRepository;
    @Mock CredentialBackfillStateRepository stateRepository;
    @Mock CredentialAuditService credentialAuditService;
    @Mock CredentialMetrics credentialMetrics;
    @Mock TransactionTemplate transactionTemplate;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final CanonicalUsernameResolver canonicalUsernameResolver =
            new CanonicalUsernameResolver(new PhoneNumberNormalizer());

    private ExistingCredentialBackfill backfill;
    private CredentialBackfillState state;
    private final List<User> users = new ArrayList<>();

    @Test
    void constructorRejectsEnabledBackfillWithoutALegacyRootComparisonValue() {
        assertThrows(IllegalStateException.class, () -> new ExistingCredentialBackfill(
                userRepository, stateRepository, passwordEncoder, canonicalUsernameResolver,
                credentialAuditService, credentialMetrics, transactionTemplate,
                PAGE_SIZE, 30, "  "));
        assertThrows(IllegalStateException.class, () -> new ExistingCredentialBackfill(
                userRepository, stateRepository, passwordEncoder, canonicalUsernameResolver,
                credentialAuditService, credentialMetrics, transactionTemplate,
                PAGE_SIZE, 30, null));
    }

    @BeforeEach
    void setUp() {
        backfill = new ExistingCredentialBackfill(
                userRepository, stateRepository, passwordEncoder, canonicalUsernameResolver,
                credentialAuditService, credentialMetrics, transactionTemplate,
                PAGE_SIZE, 30, LEGACY_ROOT_PASSWORD);

        state = CredentialBackfillState.builder()
                .jobName(ExistingCredentialBackfill.JOB_NAME)
                .scannedCount(0L)
                .matchedCount(0L)
                .updatedAt(Instant.parse("2026-12-01T00:00:00Z"))
                .build();

        lenient().when(stateRepository.findById(ExistingCredentialBackfill.JOB_NAME))
                .thenReturn(Optional.of(state));
        lenient().when(stateRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(userRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> callback = inv.getArgument(0);
            return callback.doInTransaction(null);
        });
        lenient().when(userRepository.findPageAfter(anyLong(), any(Pageable.class)))
                .thenAnswer(inv -> {
                    long cursor = inv.getArgument(0);
                    Pageable pageable = inv.getArgument(1);
                    return users.stream()
                            .filter(u -> u.getId() != null && u.getId() > cursor)
                            .sorted(Comparator.comparing(User::getId))
                            .limit(pageable.getPageSize())
                            .toList();
                });
    }

    private User user(long id, String username, String passwordHash) {
        User user = User.builder()
                .id(id)
                .username(username)
                .password(passwordHash)
                .accountStatus(AccountStatus.ACTIVE)
                .credentialStateVersion(0L)
                .build();
        users.add(user);
        return user;
    }

    private User predictableMember(long id, String phone, String hashedAs) {
        return user(id, phone, passwordEncoder.encode(hashedAs));
    }

    @Test
    void flagsPredictableCredentialWithoutResettingOrChangingThePassword() {
        User member = predictableMember(1L, "0240000001", "0240000001");
        String originalHash = member.getPassword();

        ExistingCredentialBackfill.BackfillSummary summary = backfill.backfill();

        assertTrue(member.isMustChangePassword());
        assertEquals(originalHash, member.getPassword(), "backfill must never change the password");
        assertEquals(1L, member.getCredentialStateVersion());
        assertEquals(1, summary.scanned());
        assertEquals(1, summary.matched());
        verify(userRepository).save(member);
        verify(credentialAuditService).record(CredentialAuditService.CREDENTIAL_BACKFILL_SUMMARY,
                1L, "SUCCESS", "BACKFILL_MATCHED", null, "system");
    }

    @Test
    void setsIssuedAtAndThirtyDayExpiryFromTheBackfillInstant() {
        User member = predictableMember(1L, "0240000001", "0240000001");
        Instant before = Instant.now();

        backfill.backfill();

        Instant after = Instant.now();
        assertNotNull(member.getPasswordIssuedAt());
        assertNotNull(member.getTemporaryPasswordExpiresAt());
        assertFalse(member.getPasswordIssuedAt().isBefore(before));
        assertFalse(member.getPasswordIssuedAt().isAfter(after));
        assertEquals(member.getPasswordIssuedAt().plus(30, ChronoUnit.DAYS),
                member.getTemporaryPasswordExpiresAt());
    }

    @Test
    void matchesFormattedPhoneThroughTheCanonicalUsername() {
        User member = user(1L, " +233 24-123.4567 ", passwordEncoder.encode("233241234567"));

        backfill.backfill();

        assertTrue(member.isMustChangePassword());
        assertEquals(1, state.getMatchedCount().intValue());
    }

    @Test
    void skipsAlreadRotatedHashes() {
        User member = user(1L, "0240000002", passwordEncoder.encode("Rotated!Passw0rd"));

        backfill.backfill();

        assertFalse(member.isMustChangePassword());
        assertNull(member.getPasswordIssuedAt());
        assertEquals(0L, member.getCredentialStateVersion());
        verify(userRepository, never()).save(member);
        assertEquals(0, state.getMatchedCount().intValue());
    }

    @Test
    void skipsDisabledAccounts() {
        User member = predictableMember(1L, "0240000003", "0240000003");
        member.setAccountStatus(AccountStatus.SUSPENDED);

        backfill.backfill();

        assertFalse(member.isMustChangePassword());
        verify(userRepository, never()).save(member);
        assertEquals(0, state.getMatchedCount().intValue());
    }

    @Test
    void skipsAccountsAlreadyFlaggedForRotation() {
        User member = predictableMember(1L, "0240000004", "0240000004");
        member.setMustChangePassword(true);
        member.setCredentialStateVersion(3L);

        backfill.backfill();

        assertEquals(3L, member.getCredentialStateVersion(), "must not double-increment");
        verify(userRepository, never()).save(member);
        assertEquals(0, state.getMatchedCount().intValue());
    }

    @Test
    void flagsLegacyRootDefaultButNotAGeneratedRootCredential() {
        User legacyRoot = user(1L, "super-admin", passwordEncoder.encode(LEGACY_ROOT_PASSWORD));
        legacyRoot.setRootSuperAdmin(true);
        User generatedRoot = user(2L, "super-admin-2", passwordEncoder.encode("Generated!Passw0rd"));
        generatedRoot.setRootSuperAdmin(true);

        backfill.backfill();

        assertTrue(legacyRoot.isMustChangePassword());
        assertFalse(generatedRoot.isMustChangePassword());
    }

    @Test
    void rerunsAreIdempotentAndCountersAccumulate() {
        User member = predictableMember(1L, "0240000005", "0240000005");

        backfill.backfill();
        long versionAfterFirstRun = member.getCredentialStateVersion();
        backfill.backfill();

        assertEquals(versionAfterFirstRun, member.getCredentialStateVersion(),
                "a rerun must not re-flag an already-flagged account");
        assertEquals(1L, state.getMatchedCount().longValue());
        assertEquals(2L, state.getScannedCount().longValue(),
                "scanned counters accumulate across reruns");
    }

    @Test
    void persistsCursorAndCountersAfterEveryBoundedPage() {
        for (int i = 1; i <= 5; i++) {
            predictableMember(i, "02400000" + i, "02400000" + i);
        }

        ExistingCredentialBackfill.BackfillSummary summary = backfill.backfill();

        assertEquals(5, summary.scanned());
        assertEquals(5, summary.matched());
        assertEquals(5L, state.getLastProcessedUserId().longValue());
        assertEquals(5L, state.getScannedCount().longValue());
        assertEquals(5L, state.getMatchedCount().longValue());
        assertNotNull(state.getCompletedAt());
        verify(stateRepository, org.mockito.Mockito.atLeast(3)).save(state);
        verify(credentialAuditService).record(eq(CredentialAuditService.CREDENTIAL_BACKFILL_SUMMARY),
                isNull(), eq("SUCCESS"), eq("scanned=5,matched=5,skipped=0"), isNull(), eq("system"));
    }

    @Test
    void theApplicationRunnerEntryPointExecutesTheBackfill() {
        predictableMember(1L, "0240000001", "0240000001");

        backfill.run(null);

        assertTrue(users.get(0).isMustChangePassword());
        assertEquals(1L, state.getScannedCount().longValue());
    }

    @Test
    void aTransactionThatReturnsNoOutcomeStopsTheRun() {
        predictableMember(1L, "0240000001", "0240000001");
        doReturn(null).when(transactionTemplate).execute(any());

        ExistingCredentialBackfill.BackfillSummary summary = backfill.backfill();

        assertEquals(0, summary.scanned());
        assertEquals(0, summary.matched());
        assertNull(state.getCompletedAt());
    }

    @Test
    void aMissingStateRecordStartsAtZeroAndCreatesANewMarker() {
        when(stateRepository.findById(ExistingCredentialBackfill.JOB_NAME))
                .thenReturn(Optional.empty());

        ExistingCredentialBackfill.BackfillSummary summary = backfill.backfill();

        assertEquals(0, summary.scanned());
        ArgumentCaptor<CredentialBackfillState> saved =
                ArgumentCaptor.forClass(CredentialBackfillState.class);
        verify(stateRepository, org.mockito.Mockito.atLeastOnce()).save(saved.capture());
        assertEquals(ExistingCredentialBackfill.JOB_NAME, saved.getValue().getJobName());
        assertEquals(0L, saved.getValue().getScannedCount().longValue());
        assertEquals(0L, saved.getValue().getMatchedCount().longValue());
        assertNotNull(saved.getValue().getUpdatedAt());
    }

    @Test
    void aCompletedRunRestartsFromTheFirstPage() {
        state.setCompletedAt(Instant.parse("2026-12-01T01:00:00Z"));
        state.setLastProcessedUserId(99L);
        predictableMember(1L, "0240000001", "0240000001");

        ExistingCredentialBackfill.BackfillSummary summary = backfill.backfill();

        assertEquals(1, summary.scanned());
        assertEquals(1L, state.getLastProcessedUserId().longValue());
    }

    @Test
    void anInterruptedRunWithoutACursorResumesFromZero() {
        state.setCompletedAt(null);
        state.setLastProcessedUserId(null);
        predictableMember(1L, "0240000001", "0240000001");

        ExistingCredentialBackfill.BackfillSummary summary = backfill.backfill();

        assertEquals(1, summary.scanned());
    }

    @Test
    void anAccountWithoutAnIdKeepsThePreviousCursor() {
        User anonymous = User.builder().username("0240000001")
                .password(passwordEncoder.encode("0240000001"))
                .accountStatus(AccountStatus.ACTIVE).credentialStateVersion(0L).build();
        when(userRepository.findPageAfter(anyLong(), any(Pageable.class)))
                .thenReturn(List.of(anonymous));

        ExistingCredentialBackfill.BackfillSummary summary = backfill.backfill();

        assertEquals(1, summary.scanned());
        assertEquals(1, summary.matched());
        assertEquals(0L, state.getLastProcessedUserId());
    }

    @Test
    void skipsAccountsWithoutAStoredHash() {
        User member = user(1L, "0240000001", null);

        backfill.backfill();

        assertFalse(member.isMustChangePassword());
        assertEquals(0, state.getMatchedCount().intValue());
    }

    @Test
    void skipsAccountsWhoseStoredHashIsBlank() {
        User member = user(1L, "0240000001", "   ");

        backfill.backfill();

        assertFalse(member.isMustChangePassword());
        assertEquals(0, state.getMatchedCount().intValue());
    }

    @Test
    void skipsAccountsWhoseCanonicalUsernameIsBlank() {
        User member = user(1L, "", passwordEncoder.encode("0240000001"));

        backfill.backfill();

        assertFalse(member.isMustChangePassword());
        assertEquals(0, state.getMatchedCount().intValue());
    }

    @Test
    void aMalformedStoredHashIsTreatedAsNotPredictable() {
        PasswordEncoder throwing = new PasswordEncoder() {
            @Override
            public String encode(CharSequence rawPassword) {
                return "encoded";
            }

            @Override
            public boolean matches(CharSequence rawPassword, String encodedPassword) {
                throw new IllegalArgumentException("malformed hash");
            }
        };
        ExistingCredentialBackfill tolerant = new ExistingCredentialBackfill(
                userRepository, stateRepository, throwing, canonicalUsernameResolver,
                credentialAuditService, credentialMetrics, transactionTemplate,
                PAGE_SIZE, 30, LEGACY_ROOT_PASSWORD);
        User member = user(1L, "0240000001", "not-a-bcrypt-hash");

        ExistingCredentialBackfill.BackfillSummary summary = tolerant.backfill();

        assertFalse(member.isMustChangePassword());
        assertEquals(1, summary.scanned());
        assertEquals(0, summary.matched());
    }

    @Test
    void nullCountersAreTreatedAsZeroWhenAccumulating() {
        state.setScannedCount(null);
        state.setMatchedCount(null);
        predictableMember(1L, "0240000001", "0240000001");

        backfill.backfill();

        assertEquals(1L, state.getScannedCount().longValue());
        assertEquals(1L, state.getMatchedCount().longValue());
    }
}
