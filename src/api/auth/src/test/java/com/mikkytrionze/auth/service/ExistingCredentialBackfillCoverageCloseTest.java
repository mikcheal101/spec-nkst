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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionCallback;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Coverage-close tests for {@link ExistingCredentialBackfill}: the null-cursor resume
 * branch and the inactive-account skip branch.
 */
@ExtendWith(MockitoExtension.class)
class ExistingCredentialBackfillCoverageCloseTest {

    @Mock UserRepository userRepository;
    @Mock CredentialBackfillStateRepository stateRepository;
    @Mock CredentialAuditService credentialAuditService;
    @Mock CredentialMetrics credentialMetrics;
    @Mock org.springframework.transaction.support.TransactionTemplate transactionTemplate;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final CanonicalUsernameResolver canonicalUsernameResolver =
            new CanonicalUsernameResolver(new PhoneNumberNormalizer());

    private ExistingCredentialBackfill backfill;

    @BeforeEach
    void setUp() {
        backfill = new ExistingCredentialBackfill(userRepository, stateRepository,
                passwordEncoder, canonicalUsernameResolver, credentialAuditService,
                credentialMetrics, transactionTemplate, 2, 30, "ChangeMe!123");
        lenient().when(stateRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(userRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> callback = inv.getArgument(0);
            return callback.doInTransaction(null);
        });
    }

    @Test
    void backfill_withNullCursorState_resumesFromZero() {
        CredentialBackfillState state = CredentialBackfillState.builder()
                .jobName(ExistingCredentialBackfill.JOB_NAME)
                .scannedCount(0L)
                .matchedCount(0L)
                .updatedAt(Instant.parse("2026-12-01T00:00:00Z"))
                .build();
        when(stateRepository.findById(ExistingCredentialBackfill.JOB_NAME))
                .thenReturn(Optional.of(state));
        when(userRepository.findPageAfter(anyLong(), any(Pageable.class)))
                .thenReturn(List.of());

        ExistingCredentialBackfill.BackfillSummary summary = backfill.backfill();

        assertEquals(0, summary.scanned());
        assertEquals(0, summary.matched());
        assertEquals(0, summary.skipped());
    }

    @Test
    void backfill_skipsInactiveAccountsWithoutTouchingThem() {
        User suspended = User.builder().id(5L).username("0240000001")
                .password(passwordEncoder.encode("0240000001"))
                .accountStatus(AccountStatus.SUSPENDED)
                .credentialStateVersion(0L)
                .build();
        CredentialBackfillState state = CredentialBackfillState.builder()
                .jobName(ExistingCredentialBackfill.JOB_NAME)
                .scannedCount(0L)
                .matchedCount(0L)
                .lastProcessedUserId(0L)
                .updatedAt(Instant.parse("2026-12-01T00:00:00Z"))
                .build();
        when(stateRepository.findById(ExistingCredentialBackfill.JOB_NAME))
                .thenReturn(Optional.of(state));
        when(userRepository.findPageAfter(anyLong(), any(Pageable.class)))
                .thenReturn(List.of(suspended));

        ExistingCredentialBackfill.BackfillSummary summary = backfill.backfill();

        assertEquals(1, summary.scanned());
        assertEquals(0, summary.matched());
        assertEquals(1, summary.skipped());
        verify(userRepository, never()).save(suspended);
    }
}
